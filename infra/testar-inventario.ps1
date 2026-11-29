# Prova do inventario de pacote (US#02.4).
#
# Monta um zip com zip dentro -- a forma do pacote do SICAR -- envia,
# manda processar e confere a lista. Depois provoca os dois casos que
# davam mentira silenciosa antes: arquivo com extensao .zip que nao e
# zip, e pacote .gz, que esta versao nao abre.
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-inventario.ps1

param([string]$Base = 'http://localhost:8080/api/v1')

if (-not $env:TOKEN) {
    Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1 primeiro'
    return
}

[Console]::OutputEncoding = [Text.Encoding]::UTF8

$dir = Join-Path $env:TEMP 'georural-inventario'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'resposta.json'

# --- 1. o pacote de verdade: zip com zip dentro
$interno = Join-Path $dir 'montar-interno'
New-Item -ItemType Directory -Force -Path "$interno\nested" | Out-Null
Set-Content "$interno\leia-me.txt" 'conteudo de teste' -Encoding UTF8
Set-Content "$interno\nested\dado.csv" "id;valor`r`n1;10" -Encoding UTF8
$zipInterno = Join-Path $dir 'extra.zip'
Compress-Archive -Path "$interno\*" -DestinationPath $zipInterno -Force

$externo = Join-Path $dir 'montar-externo'
New-Item -ItemType Directory -Force -Path "$externo\AREA_IMOVEL" | Out-Null
Set-Content "$externo\AREA_IMOVEL\AREA_IMOVEL.shp" 'shapefile de mentira' -Encoding UTF8
Set-Content "$externo\AREA_IMOVEL\AREA_IMOVEL.dbf" 'dbf de mentira' -Encoding UTF8
Set-Content "$externo\AREA_IMOVEL\AREA_IMOVEL.prj" 'SIRGAS 2000' -Encoding UTF8
Copy-Item $zipInterno "$externo\extra.zip"
$pacote = Join-Path $dir 'CAR_teste.zip'
Compress-Archive -Path "$externo\*" -DestinationPath $pacote -Force

# --- 2. os dois casos que enganavam
$falso = Join-Path $dir 'nao-e-zip.zip'
Set-Content $falso "id;nome`r`n1;isto e um csv com extensao trocada" -Encoding UTF8
$gz = Join-Path $dir 'camada.gz'
[IO.File]::WriteAllBytes($gz, [byte[]]@(0x1F, 0x8B, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))

Write-Host "=== pacote montado: $([IO.FileInfo]::new($pacote).Length) bytes"

function Enviar($rotulo, $conjunto, $comp, $arquivo) {
    $status = (& curl.exe -s -o $resp -w '%{http_code}' -X POST `
                 "$Base/conjuntos/$conjunto/arquivos" `
                 -H "Authorization: Bearer $env:TOKEN" `
                 -F "competencia=$comp" -F "arquivos=@$arquivo")
    $j = (Get-Content $resp -Raw | ConvertFrom-Json)
    Write-Host "--- envio $rotulo -> HTTP $status"
    foreach ($x in $j.arquivos) {
        Write-Host "    $($x.nomeArquivo): $($x.situacao)  id=$($x.arquivoId)  existente=$($x.arquivoExistenteId)"
    }
    if ($j.arquivos) {
        $a = $j.arquivos[0]
        return $(if ($a.arquivoId) { $a.arquivoId } else { $a.arquivoExistenteId })
    }
    return $null
}

function Processar($rotulo, $arquivoId) {
    $status = (& curl.exe -s -o $resp -w '%{http_code}' -X POST `
                 "$Base/arquivos/$arquivoId/processar" -H "Authorization: Bearer $env:TOKEN")
    $j = (Get-Content $resp -Raw | ConvertFrom-Json)
    Write-Host "--- processar $rotulo -> HTTP $status"
    if ($j.rodada) {
        foreach ($e in $j.etapas) {
            Write-Host "    etapa $($e.nome) t$($e.tentativa): $($e.situacao)"
            Write-Host "       $($e.mensagem)"
            if ($e.resultado) {
                Write-Host "       pacote=$($e.resultado.pacote) itens=$($e.resultado.itensNoPacote) completo=$($e.resultado.inventarioCompleto)"
                Write-Host "       formatos=[$($e.resultado.formatosNoPacote -join ', ')]"
            }
        }
        return $j.rodada
    }
    Write-Host "    $($j.mensagem)"
    return $null
}

function Encerrar($rodada) {
    if (-not $rodada) { return }
    & curl.exe -s -o NUL -w "    (rodada $rodada encerrada: HTTP %{http_code})`n" `
        -X POST "$Base/rodadas/$rodada/encerrar" -H "Authorization: Bearer $env:TOKEN"
}

$conjuntos = @((& curl.exe -s "$Base/conjuntos" -H "Authorization: Bearer $env:TOKEN" | ConvertFrom-Json).itens)
$alvo = ($conjuntos | Where-Object { $_.situacao -eq 'ATIVO' } | Select-Object -First 1)
if (-not $alvo) { Write-Host 'NENHUM conjunto ATIVO'; return }
Write-Host "=== conjunto $($alvo.id) ($($alvo.nome))"

$marca = (Get-Date).ToString('yyyy-MM')

$idPacote = Enviar '1 pacote de verdade' $alvo.id $marca $pacote
$rodada = Processar '1 pacote de verdade' $idPacote

Write-Host '=== conteudo do pacote (US#02.4)'
$conteudo = (& curl.exe -s "$Base/arquivos/$idPacote/conteudo?tamanho=50" -H "Authorization: Bearer $env:TOKEN" | ConvertFrom-Json)
Write-Host "    envelope: totalItens $($conteudo.totalItens)  totalPaginas $($conteudo.totalPaginas)"
foreach ($i in $conteudo.itens) {
    Write-Host "    nivel $($i.nivel)  $($i.caminho)  [$($i.formato)]  $($i.tamanhoBytes) bytes"
}
Encerrar $rodada

$idFalso = Enviar '2 extensao .zip mas nao e zip' $alvo.id $marca $falso
$rodada = Processar '2 extensao .zip mas nao e zip' $idFalso
Encerrar $rodada

$idGz = Enviar '3 pacote .gz' $alvo.id $marca $gz
$rodada = Processar '3 pacote .gz' $idGz
Encerrar $rodada
