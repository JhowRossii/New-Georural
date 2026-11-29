# Renova o token de servico usado nos testes manuais da API.
#
# Nao guarda segredo nenhum: o secret vem da variavel de ambiente da
# sessao, de um .env do projeto, ou do teclado -- nessa ordem. Por isso
# este arquivo pode ir para o Git.
#
#   .\infra\renovar-token.ps1
#   .\infra\renovar-token.ps1 -Cliente georural-portal
#
# Deixa o token em $env:TOKEN, que e variavel do processo e sobrevive
# entre comandos na mesma janela.

param([string]$Cliente = 'georural-airflow')

$raiz = Split-Path $PSScriptRoot -Parent
$candidatos = @("$raiz\backend\.env", "$raiz\infra\.env", "$raiz\.env")

function Valor($arquivo, $chave) {
    if (-not (Test-Path $arquivo)) { return $null }
    $linha = (Select-String -Path $arquivo -Pattern "^\s*$chave\s*=" -EA SilentlyContinue |
              Select-Object -First 1).Line
    if (-not $linha) { return $null }
    return ($linha -replace "^\s*$chave\s*=", '').Trim().Trim('"')
}

# --- 1. o issuer, lido do projeto e nunca fixado no codigo
$issuer = $null
foreach ($arquivo in $candidatos) {
    $v = Valor $arquivo 'KEYCLOAK_ISSUER_URI'
    if ($v) { $issuer = $v.TrimEnd('/'); break }
}
if (-not $issuer) {
    Write-Host 'NAO achei KEYCLOAK_ISSUER_URI em nenhum .env do projeto.'
    return
}

# --- 2. o secret
if (-not $env:AIRFLOW_SECRET) {
    $chaves = @('AIRFLOW_CLIENT_SECRET', 'GEORURAL_AIRFLOW_SECRET',
                'AIRFLOW_SECRET', 'KEYCLOAK_AIRFLOW_SECRET')
    foreach ($arquivo in $candidatos) {
        foreach ($chave in $chaves) {
            $v = Valor $arquivo $chave
            if ($v) {
                $env:AIRFLOW_SECRET = $v
                Write-Host "secret lido de $(Split-Path $arquivo -Leaf) ($chave)"
                break
            }
        }
        if ($env:AIRFLOW_SECRET) { break }
    }
}
if (-not $env:AIRFLOW_SECRET) {
    $seguro = Read-Host "client secret de $Cliente (so esta vez nesta janela)" -AsSecureString
    $env:AIRFLOW_SECRET = [Runtime.InteropServices.Marshal]::PtrToStringBSTR(
                            [Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro))
}

# --- 3. o token
$bruto = & curl.exe -s -X POST "$issuer/protocol/openid-connect/token" `
    -H 'Content-Type: application/x-www-form-urlencoded' `
    -d 'grant_type=client_credentials' `
    -d "client_id=$Cliente" `
    --data-urlencode "client_secret=$env:AIRFLOW_SECRET"

try { $j = $bruto | ConvertFrom-Json } catch { $j = $null }

if ($j.access_token) {
    $env:TOKEN = $j.access_token
    Write-Host "token renovado para $Cliente, expira em $($j.expires_in)s"
} else {
    # Secret errado nao fica guardado: senao toda renovacao seguinte
    # falharia igual e nao haveria como digitar outro sem reabrir a janela.
    $env:AIRFLOW_SECRET = $null
    Write-Host "falhou, secret descartado da sessao. resposta do Keycloak: $bruto"
}
