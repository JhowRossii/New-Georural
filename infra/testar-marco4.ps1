# Prova do marco 4: US#14 (regras), US#04 (IAE), US#15 (publicar) e
# US#05 (mapa).
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-marco4.ps1
#
# O embargo e sintetico e posicionado em cima do imovel REAL do CAR de
# Coronel Domingos Soares. Dois dos tres se sobrepoem DENTRO do imovel,
# e e isso que separa um IAE certo de um errado: medindo contra o
# dissolvido da 16,7653 ha; somando as partes daria 21,5885. O terceiro
# cai fora e nao pode aparecer em lugar nenhum.
#
# Os numeros vieram de recorte de poligono mais integral elipsoidal,
# calculados fora do banco.

param([string]$Base = 'http://localhost:8080/api/v1')

if (-not $env:TOKEN) { Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1'; return }

$dir = Join-Path $env:TEMP 'georural-m4'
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

# Antes de tudo: a API respondeu? HTTP 000 e curl sem conexao, e
# seguir dali produz vinte linhas vazias que escondem a causa.
$vivo = (& curl.exe -s -o $resp -w '%{http_code}' "$Base/tipos-conjunto" -H "Authorization: Bearer $env:TOKEN")
if ($vivo -ne '200') { Write-Host "  A API respondeu HTTP $vivo. A aplicacao esta no ar?"; return }
Write-Host "API no ar."

$comp = (Get-Date).ToString('yyyy-MM')
$marca = (Get-Date).Ticks

# ---------------------------------------------------------------------
# 1. US#14: as regras semeadas pela V016
# ---------------------------------------------------------------------
Write-Host '=== 1. US#14: regras de calculo'
$regras = Ler "$Base/regras"
Write-Host "    regras cadastradas: $($regras.totalItens)"
foreach ($r in $regras.itens) {
    Write-Host ("    {0,-8} v{1} {2,-12} {3} parametro(s)" -f $r.indicador, $r.versao, $r.situacao, $r.parametros.Count)
}
$iaeVigente = (Ler "$Base/regras/IAE/vigente")
Write-Host "    IAE vigente: regra $($iaeVigente.id) v$($iaeVigente.versao)"

# o historico: cria uma versao nova em rascunho e promove
$corpo = '{"indicador":"IAE","descricao":"Teste de historico ' + $marca + '","parametros":[{"chave":"tolerancia_teste","valor":"0.05","unidade":"METRO","descricao":"So para provar que parametro entra junto."}]}'
$r = Chamar POST "$Base/regras" $corpo
Write-Host "    nova versao do IAE: HTTP $($r.status) -- v$($r.corpo.versao) $($r.corpo.situacao), $($r.corpo.parametros.Count) parametro(s)"
$novaRegra = $r.corpo
$parametrosEntraram = ($r.corpo.parametros.Count -eq 1)

# ---------------------------------------------------------------------
# 2. achar a rodada do CAR ja tratada
# ---------------------------------------------------------------------
Write-Host '=== 2. localizando o imovel ja tratado'
$conjuntos = @((Ler "$Base/conjuntos").itens)
$cImovel = ($conjuntos | Where-Object { $_.tipoCodigo -eq 'IMOVEL_RURAL' } | Select-Object -First 1)
if (-not $cImovel) { Write-Host '  nao ha conjunto de IMOVEL_RURAL -- rode o testar-marco3 antes'; return }

$acervo = @((Ler "$Base/conjuntos/$($cImovel.id)/arquivos?tamanho=50").itens)
if (-not $acervo) { Write-Host '  o conjunto de imoveis nao tem arquivo'; return }
$arqImovel = $acervo[0].id
$rodadaImovel = "georural-c$($cImovel.id)-a$arqImovel"
Write-Host "    conjunto $($cImovel.id), arquivo $arqImovel, rodada $rodadaImovel"

$trat = Ler "$Base/rodadas/$rodadaImovel/tratamento"
$camadaImovel = ($trat.camadas | Where-Object { $_.camada -like '*Imovel*' } | Select-Object -First 1).camada
if (-not $camadaImovel) { Write-Host '  nao achei a camada do imovel na zona tratada'; return }
Write-Host "    camada do imovel: $camadaImovel"

# ---------------------------------------------------------------------
# 3. o embargo sintetico, em cima do imovel real
# ---------------------------------------------------------------------
Write-Host '=== 3. embargos de teste'
$tipos = @((Ler "$Base/tipos-conjunto").itens)
$tEmb = ($tipos | Where-Object { $_.codigo -eq 'EMBARGO' } | Select-Object -First 1)
if (-not $tEmb) { Write-Host '  nao achei o tipo EMBARGO'; return }

$cEmb = ($conjuntos | Where-Object { $_.tipoCodigo -eq 'EMBARGO' } | Select-Object -First 1)
if (-not $cEmb) {
    $fontes = @((Ler "$Base/fontes").itens)
    $ibama = ($fontes | Where-Object { $_.sigla -eq 'IBAMA' } | Select-Object -First 1)
    if (-not $ibama) {
        $r = Chamar POST "$Base/fontes" '{"nome":"Instituto Brasileiro do Meio Ambiente","sigla":"IBAMA","esfera":"FEDERAL","url":"https://dadosabertos.ibama.gov.br"}'
        $ibama = $r.corpo
    }
    $corpo = '{"fonteId":' + $ibama.id + ',"tipoId":' + $tEmb.id + ',"nome":"Embargos federais","srs":4674,"cobertura":"ESTADUAL","periodicidade":"MENSAL","formaEntrada":"UPLOAD"}'
    $r = Chamar POST "$Base/conjuntos" $corpo
    if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  $($r.texto)"; return }
    $cEmb = $r.corpo
}
Write-Host "    conjunto de embargo: $($cEmb.id)"

# E1 e E2 se sobrepoem DENTRO do imovel; E3 cai fora
$geo = Join-Path $dir 'embargos.geojson'
$texto = '{"type":"FeatureCollection","features":[' +
 '{"type":"Feature","properties":{"num_tad":"TAD-A-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-51.8560,-26.1410],[-51.8520,-26.1410],[-51.8520,-26.1380],[-51.8560,-26.1380],[-51.8560,-26.1410]]]}},' +
 '{"type":"Feature","properties":{"num_tad":"TAD-B-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-51.8535,-26.1410],[-51.8495,-26.1410],[-51.8495,-26.1380],[-51.8535,-26.1380],[-51.8535,-26.1410]]]}},' +
 '{"type":"Feature","properties":{"num_tad":"TAD-FORA-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-51.8700,-26.1500],[-51.8650,-26.1500],[-51.8650,-26.1450],[-51.8700,-26.1450],[-51.8700,-26.1500]]]}}]}'
[IO.File]::WriteAllText($geo, $texto, [Text.UTF8Encoding]::new($false))

$s = (& curl.exe -s -o $resp -w '%{http_code}' -X POST "$Base/conjuntos/$($cEmb.id)/arquivos" `
      -H "Authorization: Bearer $env:TOKEN" -F "competencia=$comp" -F "arquivos=@$geo")
$envio = (Get-Content $resp -Raw | ConvertFrom-Json)
if (-not $envio.arquivos) { Write-Host "  envio falhou: $(Get-Content $resp -Raw)"; return }
$arqEmb = if ($envio.arquivos[0].arquivoId) { $envio.arquivos[0].arquivoId } else { $envio.arquivos[0].arquivoExistenteId }
Write-Host "    $($envio.arquivos[0].nomeArquivo): $($envio.arquivos[0].situacao)  id=$arqEmb"

$r = Chamar POST "$Base/arquivos/$arqEmb/processar" $null
if (-not $r.corpo.rodada -and $r.texto -match 'rodada (georural-c\d+-a\d+) aberta') {
    Chamar POST "$Base/rodadas/$($Matches[1])/encerrar" $null | Out-Null
    $r = Chamar POST "$Base/arquivos/$arqEmb/processar" $null
}
$rodadaEmb = $r.corpo.rodada
if (-not $rodadaEmb) { Write-Host "  processar falhou: $($r.texto)"; return }

$r = Chamar POST "$Base/rodadas/$rodadaEmb/etapas/TRATAMENTO/reexecutar" $null
$camadaEmb = $null
foreach ($e in $r.corpo.etapas) {
    if ($e.nome -eq 'TRATAMENTO') {
        Write-Host "    tratamento: $($e.situacao) -- $($e.mensagem)"
        foreach ($c in $e.resultado.camadasTratadas) {
            Write-Host ("      camada {0}: {1} feicoes, {2} ha, dissolvido {3} ha" -f $c.camada, $c.feicoes, $c.areaHa, $c.areaDissolvidaHa)
            $camadaEmb = $c.camada
        }
    }
}
if (-not $camadaEmb) { Write-Host '  o embargo nao chegou a zona tratada'; return }

# ---------------------------------------------------------------------
# 4. US#04: o IAE
# ---------------------------------------------------------------------
Write-Host '=== 4. US#04: calculando o IAE'
$url = "$Base/rodadas/$rodadaImovel/indicadores/iae?camadaImovel=$camadaImovel&rodadaEmbargo=$rodadaEmb&camadaEmbargo=$camadaEmb&competencia=$comp"
$r = Chamar POST $url $null
Write-Host "    HTTP $($r.status)"
if ($r.status -ne '200') { Write-Host "    $($r.texto)"; return }
$versao = $r.corpo
Write-Host "    versao $($versao.id), $($versao.registros) registro(s), situacao $($versao.situacao)"
Write-Host "    hash $($versao.hash)"
foreach ($i in $versao.insumos) { Write-Host "      insumo $($i.papel): $($i.rodada) camada $($i.camada), $($i.feicoes) feicoes" }

$resultados = @((Ler "$Base/versoes/$($versao.id)/resultados").itens)
$somaDetalhes = 0.0; $primeiro = $null
foreach ($x in $resultados) {
    if (-not $primeiro) { $primeiro = $x }
    Write-Host ("    imovel {0}: area {1} ha, embargado {2} ha ({3}%), {4} embargo(s)" -f $x.identificador, $x.areaBaseHa, $x.valorHa, $x.valorPct, $x.ocorrencias)
    foreach ($d in $x.detalhes) { Write-Host ("        {0} {1}: {2} ha ({3}%)" -f $d.categoria, $d.identificador, $d.areaHa, $d.pct) }
}
if ($primeiro) { foreach ($d in $primeiro.detalhes) { $somaDetalhes += [double]$d.areaHa } }

# ---------------------------------------------------------------------
# 5. US#15: qualidade, publicacao e imutabilidade
# ---------------------------------------------------------------------
Write-Host '=== 5. US#15: qualidade e publicacao'
$qual = Ler "$Base/versoes/$($versao.id)/qualidade"
Write-Host "    qualidade: aprovada=$($qual.aprovada) -- $($qual.veredito)"

$r = Chamar POST "$Base/versoes/$($versao.id)/publicar" $null
Write-Host "    publicar: HTTP $($r.status) situacao=$($r.corpo.situacao)"
$publicada = $r.corpo

$r2 = Chamar POST "$Base/versoes/$($versao.id)/publicar" $null
Write-Host "    publicar DE NOVO: HTTP $($r2.status) (tem que recusar)"
$recusouSegunda = ($r2.status -ne '200')

# ---------------------------------------------------------------------
# 6. US#05: o mapa
# ---------------------------------------------------------------------
Write-Host '=== 6. US#05: mapa'
$mapa = Ler "$Base/mapa/$($versao.id)?tolerancia=1"
Write-Host "    type=$($mapa.type)  indicadores=$($mapa.indicadores -join ',')  feicoes=$($mapa.features.Count)"
$temChave = $false; $temGeometria = $false
if ($mapa.features.Count -gt 0) {
    $p = $mapa.features[0].properties
    $temChave = ($null -ne $p.iae)
    $temGeometria = ($null -ne $mapa.features[0].geometry.type)
    Write-Host "    primeira feicao: identificador=$($p.identificador) areaHa=$($p.areaHa)"
    Write-Host "    geometria: $($mapa.features[0].geometry.type)"
    if ($temChave) { Write-Host "    iae: ha=$($p.iae.ha) pct=$($p.iae.pct) ocorrencias=$($p.iae.ocorrencias)" }
}

# ---------------------------------------------------------------------
# 7. veredito
# ---------------------------------------------------------------------
function Conferir($nome, $ok, $visto) {
    Write-Host ("    {0} {1,-42} {2}" -f $(if ($ok) { 'ok ' } else { 'FALHOU' }), $nome, $visto)
    return $ok
}
function Perto($v, $alvo, $pct) {
    if ($null -eq $v) { return $false }
    return ([math]::Abs([double]$v - $alvo) / $alvo * 100) -le $pct
}

Write-Host ''
Write-Host '=== veredito do marco 4'
$tudo = @(
  (Conferir 'US#14 regras semeadas'            ($regras.totalItens -ge 7)                    "$($regras.totalItens) regras"),
  (Conferir 'US#14 nova versao em rascunho'    ($novaRegra.situacao -eq 'RASCUNHO')          "$($novaRegra.situacao) v$($novaRegra.versao)"),
  (Conferir 'US#14 parametro entrou junto'     $parametrosEntraram                           "$($novaRegra.parametros.Count) parametro(s)"),
  (Conferir 'US#04 area pelo DISSOLVIDO'       (Perto $primeiro.valorHa 16.7653 1.0)         "$($primeiro.valorHa) ha (esperado 16,7653)"),
  (Conferir 'US#04 NAO e a soma das partes'    (-not (Perto $primeiro.valorHa 21.5885 1.0))  "somando daria 21,5885"),
  (Conferir 'US#04 percentual'                 (Perto $primeiro.valorPct 69.6602 1.0)        "$($primeiro.valorPct)% (esperado 69,66)"),
  (Conferir 'US#04 dois embargos identificados' ($primeiro.ocorrencias -eq 2)                "$($primeiro.ocorrencias)"),
  (Conferir 'US#04 soma da lista > total'      (Perto $somaDetalhes 21.5885 1.0)             "$([math]::Round($somaDetalhes,4)) ha (esperado 21,5885)"),
  (Conferir 'US#04 o de fora ficou de fora'    ($primeiro.detalhes.identificador -notcontains "TAD-FORA-$marca") "nenhum TAD-FORA"),
  (Conferir 'US#15 qualidade aprovou'          ($qual.aprovada -eq $true)                    "$($qual.veredito)"),
  (Conferir 'US#15 versao publicada'           ($publicada.situacao -eq 'PUBLICADA')         "$($publicada.situacao)"),
  (Conferir 'US#15 hash gravado'               ($publicada.hash -and $publicada.hash.Length -eq 64) "$($publicada.hash)"),
  (Conferir 'US#15 segunda publicacao recusada' $recusouSegunda                              "HTTP $($r2.status)"),
  (Conferir 'US#05 mapa tem geometria'         $temGeometria                                 "$($mapa.features[0].geometry.type)"),
  (Conferir 'US#05 legenda so com o calculado' ((($mapa.indicadores -join ',')) -eq 'iae')  "$($mapa.indicadores -join ',')"),
  (Conferir 'US#05 chave do indicador presente' $temChave                                    "iae presente nas propriedades")
)
Write-Host ''
if ($tudo -contains $false) { Write-Host '  MARCO 4 NAO fechou -- veja as linhas FALHOU' }
else { Write-Host '  MARCO 4 fechou: mediu pelo dissolvido, preservou a identidade, publicou e congelou.' }