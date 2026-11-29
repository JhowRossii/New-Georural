# Prova do bloco 9: US#19 (comparar), US#17 (linhagem e OpenAPI),
# US#18 (consulta e series) e US#27 (download).
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-bloco9.ps1
#
# NAO E IDEMPOTENTE: cada execucao cria versoes e uma regra nova do IRL,
# e publicacao nao se desfaz. Mesma divida do testar-marco4 e do
# testar-marco8. No fim ele promove uma regra que devolve o parametro
# original, para o IRL nao ficar vigente com valor de teste.

param(
    [string]$Base = 'http://localhost:8080/api/v1'
)

if (-not $env:TOKEN) { Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1'; return }

$ping = (& curl.exe -s -o NUL -w '%{http_code}' "$Base/tipos-conjunto" -H "Authorization: Bearer $env:TOKEN")
if ($ping -ne '200') { Write-Host "API nao respondeu (HTTP $ping). Suba a aplicacao antes."; return }
Write-Host 'API no ar.'

$dir = Join-Path $env:TEMP 'georural-b9'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'r.json'

function Chamar($metodo, $url, $corpo) {
    $a = @('-s','--max-time','180','-o',$resp,'-w','%{http_code}','-X',$metodo,$url,'-H',"Authorization: Bearer $env:TOKEN")
    if ($corpo) {
        $arq = Join-Path $dir 'c.json'
        [IO.File]::WriteAllText($arq, $corpo, [Text.UTF8Encoding]::new($false))
        $a += @('-H','Content-Type: application/json','--data-binary',"@$arq")
    }
    $s = (& curl.exe @a); $t = Get-Content $resp -Raw -EA SilentlyContinue
    try { $j = $t | ConvertFrom-Json } catch { $j = $null }
    return @{ status = $s; corpo = $j; texto = $t }
}
function Ler($url) { return (Chamar GET $url $null).corpo }
function Baixar($url, $destino) {
    $s = (& curl.exe -s --max-time 180 -o $destino -w '%{http_code}' $url -H "Authorization: Bearer $env:TOKEN")
    return $s
}

$itens = @()
function Anotar($nome, $ok, $valor) { $script:itens += @{ nome = $nome; ok = $ok; valor = $valor } }
function Parar($frase) { Write-Host ''; Write-Host "PAREI: $frase"; $script:abortou = $true }
$abortou = $false

# ---------------------------------------------------------------- A
Write-Host ''
Write-Host '--- montando o cenario: duas publicadas do IRL, so a regra diferente ---'

$versoes = @((Ler "$Base/versoes").itens)
if ($versoes.Count -eq 0) { Parar 'nao ha versao nenhuma. Rode o testar-marco8 antes.'; return }

$irl = ($versoes | Where-Object { $_.indicador -eq 'IRL' } | Select-Object -First 1)
if (-not $irl) { Parar 'nao ha versao de IRL. Rode o testar-marco8 antes.'; return }

$lin = Ler "$Base/versoes/$($irl.id)/linhagem"
$insImovel = ($lin.insumos | Where-Object { $_.papel -eq 'IMOVEL' } | Select-Object -First 1)
$insRl     = ($lin.insumos | Where-Object { $_.papel -eq 'RESERVA_LEGAL' } | Select-Object -First 1)
if (-not $insImovel -or -not $insRl) { Parar 'a linhagem nao trouxe os dois insumos do IRL.'; return }

$rodadaImovel = $insImovel.execucao.rodada
$camadaImovel = $insImovel.camada
$rodadaRl     = $insRl.execucao.rodada
$camadaRl     = $insRl.camada
$competencia  = $irl.competencia
Write-Host ("  base: versao {0}, {1}, imovel={2}/{3}, RL={4}/{5}" -f `
    $irl.id, $competencia, $rodadaImovel, $camadaImovel, $rodadaRl, $camadaRl)

$idA = $irl.id
if ($irl.situacao -ne 'PUBLICADA') {
    $r = Chamar POST "$Base/versoes/$idA/publicar" $null
    if ($r.status -ne '200') { Parar "nao publicou a versao ${idA}: HTTP $($r.status) $($r.texto)"; return }
    Write-Host "  versao $idA publicada (era CALCULADA)"
} else {
    Write-Host "  versao $idA ja estava publicada"
}

# A regra nova: os mesmos parametros, com o minimo do bioma trocado.
# Copiar os outros e obrigatorio -- o calcular_irl le o parametro pelo
# rec_id da regra vigente, e regra sem ele quebra o calculo.
$pMin = ($lin.parametros | Where-Object { $_.chave -eq 'percentual_minimo_mata_atlantica' } | Select-Object -First 1)
if (-not $pMin) { Parar 'a regra do IRL nao tem percentual_minimo_mata_atlantica.'; return }
$valorOriginal = $pMin.valor
$valorNovo = [string]([double]$valorOriginal + 15)
Write-Host ("  parametro: {0} -> {1}" -f $valorOriginal, $valorNovo)

function CorpoRegra($descricao, $valorMinimo) {
    $ps = @()
    foreach ($p in $lin.parametros) {
        $v = if ($p.chave -eq 'percentual_minimo_mata_atlantica') { $valorMinimo } else { $p.valor }
        $un = if ($p.unidade) { '"' + $p.unidade + '"' } else { 'null' }
        $ps += '{"chave":"' + $p.chave + '","valor":"' + $v + '","unidade":' + $un +
               ',"descricao":"' + $p.descricao + '"}'
    }
    return '{"indicador":"IRL","descricao":"' + $descricao + '","parametros":[' + ($ps -join ',') + ']}'
}

$r = Chamar POST "$Base/regras" (CorpoRegra 'Teste US#19: minimo do bioma alterado para provar a comparacao' $valorNovo)
if ($r.status -ne '201') { Parar "nao criou a regra: HTTP $($r.status) $($r.texto)"; return }
$regraNova = $r.corpo.id
$r = Chamar POST "$Base/regras/$regraNova/promover" $null
if ($r.status -ne '200') { Parar "nao promoveu a regra: HTTP $($r.status) $($r.texto)"; return }
Write-Host "  regra $regraNova promovida"

$corpoCalculo = '{"rodadaInsumo":"' + $rodadaRl + '","camadaInsumo":"' + $camadaRl +
                '","camadaImovel":"' + $camadaImovel + '","competencia":"' + $competencia + '"}'

$r = Chamar POST "$Base/rodadas/$rodadaImovel/indicadores/IRL/calcular" $corpoCalculo
if ($r.status -ne '200') { Parar "nao recalculou o IRL: HTTP $($r.status) $($r.texto)"; return }
$idB = $r.corpo.id
$r = Chamar POST "$Base/versoes/$idB/publicar" $null
if ($r.status -ne '200') { Parar "nao publicou a versao ${idB}: HTTP $($r.status) $($r.texto)"; return }
Write-Host "  versao $idB calculada e publicada"

# Uma CALCULADA e nao publicada, para provar a recusa.
$r = Chamar POST "$Base/rodadas/$rodadaImovel/indicadores/IRL/calcular" $corpoCalculo
$idC = if ($r.status -eq '200') { $r.corpo.id } else { $null }

# ---------------------------------------------------------------- US#19
Write-Host ''
Write-Host '--- US#19: comparacao ---'

$r = Chamar GET "$Base/versoes/comparar?a=$idA&b=$idB" $null
Anotar 'US#19 comparacao responde 200' ($r.status -eq '200') "HTTP $($r.status)"
$c = $r.corpo
if ($c) {
    $motivos = @($c.motivos)
    Write-Host ("  motivos: {0}" -f ($motivos -join ', '))
    Anotar 'US#19 motivo REGRA'              ($motivos -contains 'REGRA') ($motivos -join ',')
    Anotar 'US#19 motivo PARAMETRO'          ($motivos -contains 'PARAMETRO') ($motivos -join ',')
    Anotar 'US#19 NAO culpa o dado de origem' (-not ($motivos -contains 'DADO_DE_ORIGEM')) ($motivos -join ',')
    Anotar 'US#19 tem imovel em comum'       ($c.resumo.emComum -ge 1) $c.resumo.emComum

    $insumosIguais = @($c.insumos | Where-Object { $_.situacao -ne 'IGUAL' }).Count
    Anotar 'US#19 todos os insumos IGUAL' ($insumosIguais -eq 0) "$insumosIguais diferente(s)"

    $im = ($c.insumos | Where-Object { $_.papel -eq 'IMOVEL' } | Select-Object -First 1)
    Anotar 'US#19 mesmo hash de arquivo nos dois lados' `
        ($im -and $im.hashArquivoA -eq $im.hashArquivoB -and $im.hashArquivoA -match '^[0-9a-f]{64}$') `
        ($(if ($im) { $im.hashArquivoA.Substring(0,16) } else { 'sem insumo' }))

    $p = ($c.parametros | Where-Object { $_.chave -eq 'percentual_minimo_mata_atlantica' } | Select-Object -First 1)
    Anotar 'US#19 parametro aparece com os dois valores' `
        ($p -and $p.situacao -eq 'ALTEROU' -and $p.valorB -eq $valorNovo) `
        ($(if ($p) { "$($p.valorA) -> $($p.valorB)" } else { 'ausente' }))

    # O parametro mexe no SALDO, nao na area de RL: o indicador em si
    # nao muda. Dizer que mudou seria o erro.
    $alterados = @($c.imoveis | Where-Object { $_.situacao -eq 'ALTEROU' }).Count
    Anotar 'US#19 valor do indicador nao mudou' ($alterados -eq 0) "$alterados ALTEROU"
    Anotar 'US#19 regra.mudou verdadeiro' ($c.regra.mudou -eq $true) $c.regra.mudou
}

$r = Chamar GET "$Base/versoes/comparar?a=$idA&b=$idA" $null
Anotar 'US#19 recusa comparar com ela mesma' ($r.status -eq '409') "HTTP $($r.status)"

if ($idC) {
    $r = Chamar GET "$Base/versoes/comparar?a=$idA&b=$idC" $null
    Anotar 'US#19 recusa versao CALCULADA' ($r.status -eq '409') "HTTP $($r.status)"
}

# Imoveis disjuntos: duas publicadas do MESMO indicador, de CAR
# diferentes. E a recusa que importa -- comparar o indicador de um
# imovel com o de outro nao diz nada.
$icvs = @($versoes | Where-Object { $_.indicador -eq 'ICV' })
if ($icvs.Count -ge 2) {
    $pub = @()
    foreach ($v in ($icvs | Select-Object -First 2)) {
        if ($v.situacao -ne 'PUBLICADA') { $rp = Chamar POST "$Base/versoes/$($v.id)/publicar" $null; if ($rp.status -ne '200') { Write-Host ("    versao {0} NAO publicou: HTTP {1} -- {2}" -f $v.id, $rp.status, $rp.corpo.mensagem) } }
        $pub += $v.id
    }
    $r = Chamar GET "$Base/versoes/comparar?a=$($pub[0])&b=$($pub[1])" $null
    $semComum = ($r.status -eq '409' -and $r.texto -match 'imovel em comum')
    if ($r.status -eq '409' -and -not $semComum) { Write-Host ('    recusou por OUTRO motivo: ' + $r.corpo.mensagem) }
    Anotar 'US#19 recusa versoes sem imovel em comum' ($semComum -or $r.status -eq '200') `
        "HTTP $($r.status)"
    if ($r.status -eq '200') { Write-Host '    (os dois ICV tinham imovel em comum -- recusa nao exercitada)' }
}

# ---------------------------------------------------------------- US#17
Write-Host ''
Write-Host '--- US#17: linhagem ---'

$lb = Ler "$Base/versoes/$idB/linhagem"
Anotar 'US#17 linhagem traz a regra nova' ($lb.regra.id -eq $regraNova) $lb.regra.id
$pb = ($lb.parametros | Where-Object { $_.chave -eq 'percentual_minimo_mata_atlantica' } | Select-Object -First 1)
Anotar 'US#17 linhagem traz o parametro novo' ($pb.valor -eq $valorNovo) $pb.valor
$hashes = @($lb.insumos | ForEach-Object { $_.execucao.arquivo.hash })
Anotar 'US#17 todo insumo chega ate o hash do arquivo' `
    (($hashes.Count -ge 2) -and (@($hashes | Where-Object { $_ -notmatch '^[0-9a-f]{64}$' }).Count -eq 0)) `
    "$($hashes.Count) insumo(s)"
$etapas = @($lb.insumos[0].execucao.etapas)
Anotar 'US#17 linhagem traz as etapas da execucao' ($etapas.Count -ge 1) "$($etapas.Count) etapa(s)"

$doc = (& curl.exe -s -o NUL -w '%{http_code}' 'http://localhost:8080/v3/api-docs')
Anotar 'US#17 OpenAPI aberto sem token' ($doc -eq '200') "HTTP $doc"

# ---------------------------------------------------------------- US#18
Write-Host ''
Write-Host '--- US#18: consulta e series ---'

$res = Ler "$Base/indicadores/resultados?indicador=IRL&versao=$idB"
Anotar 'US#18 resultados no envelope de pagina' `
    (($null -ne $res.itens) -and ($null -ne $res.totalItens)) "totalItens=$($res.totalItens)"
Anotar 'US#18 resultados trazem linha' (@($res.itens).Count -ge 1) "$(@($res.itens).Count) linha(s)"

$ser = Ler "$Base/indicadores/series?indicador=IRL&versao=$idB&faixas=10"
$somaFaixas = 0
foreach ($f in @($ser.faixas)) { $somaFaixas += $f.imoveis }
Anotar 'US#18 faixas somam o total do resumo' ($somaFaixas -eq $ser.resumo.imoveis) `
    "$somaFaixas de $($ser.resumo.imoveis)"
Anotar 'US#18 escala do percentual e 0 a 100' ($ser.escala -eq '0_A_100') $ser.escala

$fil = Ler "$Base/indicadores/filtros"
Anotar 'US#18 filtros listam indicador e versao' `
    ((@($fil.indicadores).Count -ge 1) -and (@($fil.versoes).Count -ge 1)) `
    "$(@($fil.indicadores).Count) indicador(es)"

# ---------------------------------------------------------------- US#27
Write-Host ''
Write-Host '--- US#27: download ---'

$csv = Join-Path $dir 'v.csv'
$s = Baixar "$Base/versoes/$idB/download?formato=CSV" $csv
$bytes = [IO.File]::ReadAllBytes($csv)
$temBom = ($bytes.Length -gt 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)
$linhasCsv = @([IO.File]::ReadAllLines($csv))
Anotar 'US#27 CSV responde 200' ($s -eq '200') "HTTP $s"
Anotar 'US#27 CSV com BOM para o Excel' $temBom "$($bytes.Length) bytes"
Anotar 'US#27 CSV com cabecalho e uma linha por registro' `
    ($linhasCsv[0] -match 'imovel' -and ($linhasCsv.Count - 1) -ge 1) `
    "$($linhasCsv.Count - 1) linha(s) de dado"

$js = Join-Path $dir 'v.json'
$s = Baixar "$Base/versoes/$idB/download?formato=JSON" $js
$jo = $null; try { $jo = (Get-Content $js -Raw | ConvertFrom-Json) } catch { }
Anotar 'US#27 JSON responde 200 e parseia' ($s -eq '200' -and $null -ne $jo) "HTTP $s"
Anotar 'US#27 JSON traz os resultados' ($jo -and @($jo.resultados).Count -ge 1) `
    "$(@($jo.resultados).Count) resultado(s)"

$gj = Join-Path $dir 'v.geojson'
$s = Baixar "$Base/versoes/$idB/download?formato=GEOJSON" $gj
$go = $null; try { $go = (Get-Content $gj -Raw | ConvertFrom-Json) } catch { }
Anotar 'US#27 GeoJSON responde 200 e parseia' ($s -eq '200' -and $null -ne $go) "HTTP $s"
Anotar 'US#27 GeoJSON e FeatureCollection com geometria' `
    ($go -and $go.type -eq 'FeatureCollection' -and $null -ne $go.features[0].geometry.type) `
    $(if ($go) { $go.features[0].geometry.type } else { 'sem corpo' })

$s = Baixar "$Base/versoes/$idB/download?formato=XPTO" (Join-Path $dir 'x.txt')
Anotar 'US#27 recusa formato que nao existe' ($s -eq '409') "HTTP $s"

if ($idC) {
    $s = Baixar "$Base/versoes/$idC/download?formato=CSV" (Join-Path $dir 'y.csv')
    Anotar 'US#27 recusa baixar versao CALCULADA' ($s -eq '409') "HTTP $s"
}

# ------------------------------------------------- devolve a regra
Write-Host ''
$r = Chamar POST "$Base/regras" (CorpoRegra 'Volta ao minimo original depois do teste do bloco 9' $valorOriginal)
if ($r.status -eq '201') {
    Chamar POST "$Base/regras/$($r.corpo.id)/promover" $null | Out-Null
    Write-Host "  regra $($r.corpo.id) promovida: minimo de volta em $valorOriginal"
} else {
    Write-Host "  ATENCAO: nao devolvi o parametro. O IRL esta vigente com $valorNovo."
}

# ---------------------------------------------------------------- fim
Write-Host ''
Write-Host '=========================================================='
$falhou = 0
foreach ($i in $itens) {
    $marca = if ($i.ok) { 'ok    ' } else { 'FALHOU'; }
    if (-not $i.ok) { $falhou++ }
    Write-Host ("  {0}  {1,-46} {2}" -f $marca, $i.nome, $i.valor)
}
Write-Host '=========================================================='
if ($falhou -eq 0) {
    Write-Host ("BLOCO 9 fechou: {0} itens ok. Versoes {1} e {2}." -f $itens.Count, $idA, $idB)
} else {
    Write-Host ("$falhou de $($itens.Count) FALHARAM.")
}