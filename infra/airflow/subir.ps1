# Sobe o ambiente do Airflow do GeoRural.
#
# Idempotente: rodar de novo nao refaz o .env, nao troca a senha e nao
# rebaixa o historico. Na primeira vez baixa ~2 GB de imagem.
#
#   cd infra\airflow
#   .\subir.ps1
#
# Se o PowerShell recusar o script:
#   Set-ExecutionPolicy -Scope CurrentUser RemoteSigned

$aqui = $PSScriptRoot
$raiz = Split-Path (Split-Path $aqui -Parent) -Parent
$env_ = "$aqui\.env"

# A 8081 costuma estar ocupada pelo Airflow do projeto anterior, do
# mesmo jeito que a 8180 esta pelo Keycloak antigo. Procurar porta
# livre evita que uma maquina nova trave na primeira subida.
function PortaLivre($inicio) {
    foreach ($numero in $inicio..($inicio + 30)) {
        if (-not (Get-NetTCPConnection -LocalPort $numero -State Listen -EA SilentlyContinue)) {
            return $numero
        }
    }
    return $inicio
}

function Valor($arquivo, $chave) {
    if (-not (Test-Path $arquivo)) { return $null }
    $linha = (Select-String -Path $arquivo -Pattern "^\s*$chave\s*=" -EA SilentlyContinue |
              Select-Object -First 1).Line
    if (-not $linha) { return $null }
    return ($linha -replace "^\s*$chave\s*=", '').Trim().Trim('"')
}

Write-Host ''
Write-Host '--- 1. o motor do Docker'
docker info 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) {
    Write-Host '  FALHOU. Abra o Docker Desktop e espere "Engine running".'
    return
}
Write-Host '  ok   Docker respondendo'

if (-not (Test-Path $env_)) {
    Write-Host ''
    Write-Host '--- 2. primeira vez: gerando o .env'

    # O issuer vem do projeto, nunca fixado no codigo -- mesma regra do
    # renovar-token.ps1. Assim o nome do realm nao se repete em dois
    # lugares que podem divergir.
    $candidatos = @("$raiz\backend\.env", "$raiz\infra\.env", "$raiz\.env")
    $issuer = $null
    foreach ($arquivo in $candidatos) {
        $v = Valor $arquivo 'KEYCLOAK_ISSUER_URI'
        if ($v) { $issuer = $v.TrimEnd('/'); break }
    }
    if (-not $issuer) {
        Write-Host '  FALHOU: nao achei KEYCLOAK_ISSUER_URI em nenhum .env do projeto.'
        return
    }

    # Dentro do container, localhost e o proprio container.
    $issuerContainer = $issuer -replace 'localhost', 'host.docker.internal' `
                               -replace '127\.0\.0\.1', 'host.docker.internal'
    Write-Host "  ok   issuer: $issuerContainer"

    $segredo = $env:AIRFLOW_SECRET
    if (-not $segredo) {
        foreach ($arquivo in $candidatos) {
            foreach ($chave in @('AIRFLOW_CLIENT_SECRET', 'GEORURAL_AIRFLOW_SECRET',
                                 'AIRFLOW_SECRET', 'KEYCLOAK_AIRFLOW_SECRET')) {
                $v = Valor $arquivo $chave
                if ($v) {
                    $segredo = $v
                    Write-Host "  ok   secret lido de $(Split-Path $arquivo -Leaf) ($chave)"
                    break
                }
            }
            if ($segredo) { break }
        }
    }
    if (-not $segredo) {
        $seguro = Read-Host '  client secret de georural-airflow' -AsSecureString
        $segredo = [Runtime.InteropServices.Marshal]::PtrToStringBSTR(
                     [Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro))
    }
    if (-not $segredo) {
        Write-Host '  FALHOU: sem secret nao da para pegar token.'
        return
    }

    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $rng.Dispose()
    $fernet = ([Convert]::ToBase64String($bytes) -replace '\+', '-' -replace '/', '_')

    # Segredo da autenticacao interna do Airflow. Todos os containers
    # precisam do MESMO: sem ele cada um gera o seu e nenhuma task roda.
    $bytesJwt = New-Object byte[] 64
    $rngJwt = [Security.Cryptography.RandomNumberGenerator]::Create()
    $rngJwt.GetBytes($bytesJwt)
    $rngJwt.Dispose()
    $jwt = ([Convert]::ToBase64String($bytesJwt) -replace '\+', '-' -replace '/', '_' -replace '=', '')

    $conteudo = @(
        "AIRFLOW_PORTA=$(PortaLivre 8081)",
        "AIRFLOW_FERNET_KEY=$fernet",
        "AIRFLOW_JWT_SECRET=$jwt",
        'GEORURAL_API=http://host.docker.internal:8080',
        "GEORURAL_ISSUER=$issuerContainer",
        'GEORURAL_CLIENT_ID=georural-airflow',
        "GEORURAL_CLIENT_SECRET=$segredo"
    ) -join "`r`n"

    [IO.File]::WriteAllText($env_, $conteudo, (New-Object Text.UTF8Encoding $false))
    Write-Host '  ok   .env criado (esta no .gitignore)'
} else {
    Write-Host ''
    Write-Host '--- 2. .env ja existe, mantido'
}

$porta = Valor $env_ 'AIRFLOW_PORTA'
if (-not $porta) { $porta = '8081' }

Write-Host ''
Write-Host '--- 3. subindo'
docker compose up -d
if ($LASTEXITCODE -ne 0) { Write-Host '  FALHOU no docker compose up.'; return }

Write-Host ''
Write-Host '--- 4. esperando a interface'
$pronto = $false
foreach ($tentativa in 1..60) {
    try {
        Invoke-WebRequest "http://localhost:$porta/api/v2/version" -UseBasicParsing -TimeoutSec 3 | Out-Null
        $pronto = $true
        break
    } catch { Start-Sleep -Seconds 5 }
}
if (-not $pronto) {
    Write-Host '  nao respondeu em 5 min. Veja: docker compose logs airflow-apiserver'
    return
}
Write-Host '  ok   interface no ar'

# A senha e gerada pelo SimpleAuthManager na primeira subida. Nao existe
# senha fixa escrita no repositorio: ela e lida daqui.
$senha = '(ainda nao gerada -- veja docker compose logs airflow-apiserver)'
$arquivoSenha = "$aqui\config\senhas-admin.json"
if (Test-Path $arquivoSenha) {
    try { $senha = (Get-Content $arquivoSenha -Raw | ConvertFrom-Json).admin } catch { }
}

Write-Host ''
Write-Host '==================================================================='
Write-Host "  Interface:  http://localhost:$porta"
Write-Host '  Usuario:    admin'
Write-Host "  Senha:      $senha"
Write-Host '==================================================================='
Write-Host ''
Write-Host '  Proximo passo, e ele nao dispara nada:'
Write-Host '    docker compose exec airflow-scheduler python /opt/airflow/verificar.py'