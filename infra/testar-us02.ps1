# Varredura da US#02 + US#07 + US#34: envio manual de arquivo.
#
# Descobre o ambiente em vez de supor: lista os conjuntos, escolhe um
# ATIVO e imprime os formatos declarados de cada tipo. Se tip_formatos
# estiver vazio (divida da US#08.1), o caso do formato estranho sai
# ACEITO -- e e melhor descobrir isso pelo teste.
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-us02.ps1
#
# Para o caso 10 (perfil sem permissao), deixe um token de AUDITOR em
# $env:TOKEN_AUDITOR antes de rodar.

param([string]$Base = 'http://localhost:8080/api/v1')

if (-not $env:TOKEN) {
    Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1 primeiro'
    return
}

# A API responde em UTF-8 e o console le como ANSI por padrao.
[Console]::OutputEncoding = [Text.Encoding]::UTF8

$dir = Join-Path $env:TEMP 'georural-us02'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'resposta.json'

$camada   = Join-Path $dir 'camada-teste.zip'
$vazio    = Join-Path $dir 'vazio.zip'
$estranho = Join-Path $dir 'coisa.exe'
# Conteudo diferente a cada execucao, de proposito: com conteudo fixo
# o hash repete, o caso 1 vira DUPLICADO da segunda rodada em diante
# e o teste passa a provar outra coisa.
$marca = (Get-Date).ToString('o')
[IO.File]::WriteAllText($camada, "id;nome;area_ha`r`n1;Imovel de teste;12.5`r`n# execucao $marca`r`n")
[IO.File]::WriteAllBytes($vazio, [byte[]]@())
[IO.File]::WriteAllText($estranho, 'nao e um formato geografico')

function Chamar($rotulo, $conjunto, $comp, $arquivos) {
    $a = @('-s', '-o', $resp, '-w', '%{http_code}', '-X', 'POST',
           "$Base/conjuntos/$conjunto/arquivos",
           '-H', "Authorization: Bearer $env:TOKEN")
    if ($null -ne $comp) { $a += @('-F', "competencia=$comp") }
    foreach ($f in $arquivos) { $a += @('-F', "arquivos=@$f") }

    $status = (& curl.exe @a)
    $corpo = Get-Content $resp -Raw -EA SilentlyContinue
    Write-Host "--- $rotulo  ->  HTTP $status"
    try {
        $j = $corpo | ConvertFrom-Json
        if ($j.arquivos) {
            Write-Host "    envio $($j.envioId)   total $($j.total)   aceitos $($j.aceitos)"
            foreach ($x in $j.arquivos) {
                Write-Host "    $($x.nomeArquivo): $($x.situacao)  id=$($x.arquivoId)  existente=$($x.arquivoExistenteId)"
                Write-Host "       motivo: $($x.motivo)"
                if ($x.hash) { Write-Host "       hash: $($x.hash)" }
            }
        } else {
            Write-Host "    $corpo"
        }
    } catch {
        Write-Host "    $corpo"
    }
}

# Le uma rota de lista exigindo o envelope da D2. Se vier array nu,
# denuncia em vez de disfarcar -- foi array nu que matou a tela de
# quarentena do projeto anterior.
function Lista($url) {
    $r = & curl.exe -s $url -H "Authorization: Bearer $env:TOKEN" | ConvertFrom-Json
    if ($null -eq $r.itens) {
        Write-Host "  ATENCAO: $url devolveu array nu, sem o envelope da D2"
        return $r
    }
    Write-Host "  envelope: pagina $($r.pagina)  tamanho $($r.tamanho)  totalItens $($r.totalItens)  totalPaginas $($r.totalPaginas)  primeira $($r.primeira)  ultima $($r.ultima)"
    return $r.itens
}

Write-Host '=== conjuntos no banco'
$conjuntos = Lista "$Base/conjuntos"
$conjuntos | ForEach-Object {
    Write-Host "  id=$($_.id)  $($_.nome)  tipo=$($_.tipoCodigo)  situacao=$($_.situacao)"
}

$alvo = ($conjuntos | Where-Object { $_.situacao -eq 'ATIVO' } | Select-Object -First 1)
if (-not $alvo) { Write-Host 'NENHUM conjunto ATIVO -- cadastre um antes'; return }
Write-Host "=== usando conjunto $($alvo.id) ($($alvo.nome)), tipo $($alvo.tipoCodigo)"

Write-Host '=== formatos declarados por tipo'
Lista "$Base/tipos-conjunto" |
    ForEach-Object { Write-Host "  $($_.codigo): [$($_.formatos -join ', ')]" }

Chamar '1 aceito'                 $alvo.id '2026'    @($camada)
Chamar '2 o mesmo de novo'        $alvo.id '2026'    @($camada)
Chamar '3 arquivo vazio'          $alvo.id '2026'    @($vazio)
Chamar '4 formato estranho'       $alvo.id '2026'    @($estranho)
Chamar '5 lote misto em 2026-03'  $alvo.id '2026-03' @($camada, $vazio, $estranho)
Chamar '6 competencia malformada' $alvo.id '26/03'   @($camada)
Chamar '7 sem competencia'        $alvo.id $null     @($camada)
Chamar '8 sem arquivo nenhum'     $alvo.id '2026'    @()
Chamar '9 conjunto inexistente'   999999   '2026'    @($camada)

if ($env:TOKEN_AUDITOR) {
    $guardado = $env:TOKEN
    $env:TOKEN = $env:TOKEN_AUDITOR
    Chamar '10 perfil sem permissao' $alvo.id '2026' @($camada)
    $env:TOKEN = $guardado
} else {
    Write-Host '--- 10 perfil sem permissao: pulado (defina $env:TOKEN_AUDITOR para rodar)'
}

Write-Host '=== US#03.1 lista do acervo'
$acervo = Lista "$Base/conjuntos/$($alvo.id)/arquivos"
$acervo | ForEach-Object {
    Write-Host "  id=$($_.id)  $($_.nomeOriginal)  comp=$($_.competencia)  $($_.tamanhoBytes) bytes  por $($_.enviadoPor)"
}

Write-Host '=== US#03.1 filtrando competencia 2026-03'
Lista "$Base/conjuntos/$($alvo.id)/arquivos?competencia=2026-03" |
    ForEach-Object { Write-Host "  id=$($_.id)  $($_.nomeOriginal)  comp=$($_.competencia)" }

Write-Host '=== US#03.1 pagina de tamanho 1 (paginacao de verdade)'
Lista "$Base/conjuntos/$($alvo.id)/arquivos?tamanho=1&pagina=0" | Out-Null

Write-Host '=== US#03.2 detalhe do primeiro arquivo'
$primeiro = ($acervo | Select-Object -First 1)
if ($primeiro) {
    $d = & curl.exe -s "$Base/arquivos/$($primeiro.id)" -H "Authorization: Bearer $env:TOKEN" | ConvertFrom-Json
    Write-Host "  $($d.nomeOriginal)  conjunto=$($d.conjuntoNome)  tipo=$($d.tipoCodigo)  fonte=$($d.fonteSigla)"
    Write-Host "  zonaAtual=$($d.zonaAtual)"
    Write-Host "  chave=$($d.chaveObjeto)"
    Write-Host "  hash=$($d.hash)"
    $d.trajetoria | ForEach-Object {
        Write-Host "  trajetoria: $($_.zona)  $($_.ocorridoEm)  por $($_.responsavel) -- $($_.detalhe)"
    }
}

Write-Host '=== US#03.2 arquivo inexistente'
& curl.exe -s -o NUL -w "  HTTP %{http_code}`n" "$Base/arquivos/999999" -H "Authorization: Bearer $env:TOKEN"
