# Prova do marco 8: US#22 (ICV), US#12 (IRL), US#24 (ISAP),
# US#25 (IDesmat) e US#26 (IFC).
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-marco8.ps1
#
# O ICV e o IRL saem de dado REAL do SICAR, ja tratado. As outras tres
# camadas sao sinteticas e posicionadas DENTRO do imovel real, para a
# area da intersecao ser a area do proprio poligono -- assim o valor
# esperado nao depende de recorte.
#
# Os numeros foram calculados fora do banco, com integral elipsoidal
# sobre o GRS80. A mesma rotina mede o imovel em 24,0673 ha, que e
# exatamente o que o Oracle mede.

param(
    [string]$Base = 'http://localhost:8080/api/v1',
    [string]$RodadaImovel = 'georural-c24-a30',
    [string]$CamadaImovel = 'Area_do_Imovel'
)

if (-not $env:TOKEN) { Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1'; return }

$ping = (& curl.exe -s -o NUL -w '%{http_code}' "$Base/tipos-conjunto" -H "Authorization: Bearer $env:TOKEN")
if ($ping -ne '200') { Write-Host "API nao respondeu (HTTP $ping). Suba a aplicacao antes."; return }
Write-Host 'API no ar.'

$dir = Join-Path $env:TEMP 'georural-m8'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'r.json'
$comp = (Get-Date).ToString('yyyy-MM')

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

$itens = @()
function Anotar($nome, $ok, $valor) { $script:itens += @{ nome = $nome; ok = $ok; valor = $valor } }
function Perto($a, $b) { return ([math]::Abs([double]$a - [double]$b) -le 0.002) }

# Sobe uma camada sintetica, abre a rodada e trata. Devolve o nome da
# camada que chegou na zona tratada.
function SubirCamada($tipoCodigo, $fonteSigla, $fonteNome, $nomeConjunto, $arquivo) {
    $tipos = @((Ler "$Base/tipos-conjunto").itens)
    $tipo = ($tipos | Where-Object { $_.codigo -eq $tipoCodigo } | Select-Object -First 1)
    if (-not $tipo) { Write-Host "  tipo $tipoCodigo nao existe no catalogo"; return $null }

    $conjuntos = @((Ler "$Base/conjuntos").itens)
    $cj = ($conjuntos | Where-Object { $_.tipoCodigo -eq $tipoCodigo } | Select-Object -First 1)
    if (-not $cj) {
        $fontes = @((Ler "$Base/fontes").itens)
        $f = ($fontes | Where-Object { $_.sigla -eq $fonteSigla } | Select-Object -First 1)
        if (-not $f) {
            $c = '{"nome":"' + $fonteNome + '","sigla":"' + $fonteSigla + '","esfera":"FEDERAL","url":"https://www.gov.br"}'
            $f = (Chamar POST "$Base/fontes" $c).corpo
        }
        $c = '{"fonteId":' + $f.id + ',"tipoId":' + $tipo.id + ',"nome":"' + $nomeConjunto + '","srs":4674,"cobertura":"ESTADUAL","periodicidade":"MENSAL","formaEntrada":"UPLOAD"}'
        $r = Chamar POST "$Base/conjuntos" $c
        if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  conjunto falhou: $($r.texto)"; return $null }
        $cj = $r.corpo
    }
    Write-Host "    conjunto ${tipoCodigo}: $($cj.id)"

    $s = (& curl.exe -s -o $resp -w '%{http_code}' -X POST "$Base/conjuntos/$($cj.id)/arquivos" `
          -H "Authorization: Bearer $env:TOKEN" -F "competencia=$comp" -F "arquivos=@$arquivo")
    $envio = (Get-Content $resp -Raw | ConvertFrom-Json)
    if (-not $envio.arquivos) { Write-Host "  envio falhou: $(Get-Content $resp -Raw)"; return $null }
    $linha = $envio.arquivos[0]
    $arqId = if ($linha.arquivoId) { $linha.arquivoId } else { $linha.arquivoExistenteId }
    Write-Host "    $($linha.nomeArquivo): $($linha.situacao)  id=$arqId  $($linha.motivo)"
    if (-not $arqId) { return $null }

    $r = Chamar POST "$Base/arquivos/$arqId/processar" $null
    if (-not $r.corpo.rodada -and $r.texto -match 'rodada (georural-c\d+-a\d+) aberta') {
        Chamar POST "$Base/rodadas/$($Matches[1])/encerrar" $null | Out-Null
        $r = Chamar POST "$Base/arquivos/$arqId/processar" $null
    }
    $rodada = $r.corpo.rodada
    if (-not $rodada) { Write-Host "  processar falhou: $($r.texto)"; return $null }

    $r = Chamar POST "$Base/rodadas/$rodada/etapas/TRATAMENTO/reexecutar" $null
    $camada = $null
    foreach ($e in $r.corpo.etapas) {
        if ($e.nome -eq 'TRATAMENTO') {
            Write-Host "    tratamento: $($e.situacao) -- $($e.mensagem)"
            foreach ($c in $e.resultado.camadasTratadas) {
                Write-Host ("      camada {0}: {1} feicoes, {2} ha, dissolvido {3} ha" -f $c.camada, $c.feicoes, $c.areaHa, $c.areaDissolvidaHa)
                $camada = $c.camada
            }
        }
    }
    if (-not $camada) { Write-Host '  a camada nao chegou a zona tratada'; return $null }
    return @{ rodada = $rodada; camada = $camada }
}

function Calcular($sigla, $rodadaInsumo, $camadaInsumo, $extra) {
    $c = '{"rodadaInsumo":"' + $rodadaInsumo + '","camadaInsumo":"' + $camadaInsumo +
         '","camadaImovel":"' + $CamadaImovel + '","competencia":"' + $comp + '"' + $extra + '}'
    $r = Chamar POST "$Base/rodadas/$RodadaImovel/indicadores/$sigla/calcular" $c
    if ($r.status -ne '200') { Write-Host "    $sigla HTTP $($r.status): $($r.texto)"; return $null }
    Write-Host ("    {0}: versao {1}, {2} registro(s), {3}" -f $sigla, $r.corpo.id, $r.corpo.registros, $r.corpo.situacao)
    return $r.corpo
}

function Resultado($versaoId) {
    $pg = Ler "$Base/versoes/$versaoId/resultados"
    return @($pg.itens)[0]
}

# ---------------------------------------------------------------------
# 1. ICV e IRL, contra o dado REAL do SICAR
# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== 1. US#22 e US#12: ICV e IRL sobre o CAR real'

$icv = Calcular 'ICV' $RodadaImovel 'Cobertura_do_Solo' ',"filtroTema":"REMANESCENTE"'
$rIcv = if ($icv) { Resultado $icv.id } else { $null }
if ($rIcv) {
    Write-Host ("      imovel {0} ha   vegetacao {1} ha   {2}%" -f $rIcv.areaBaseHa, $rIcv.valorHa, $rIcv.valorPct)
    Anotar 'US#22 imovel contado uma vez' ($icv.registros -eq 1) "$($icv.registros) registro(s)"
    Anotar 'US#22 ICV pelo remanescente'  (Perto $rIcv.valorHa 15.3630) "$($rIcv.valorHa) ha (esperado 15,3630)"
    Anotar 'US#22 ICV percentual'         (Perto $rIcv.valorPct 63.8335) "$($rIcv.valorPct)% (esperado 63,83)"
    Anotar 'US#22 cobertura nao somada'   ($rIcv.valorHa -lt 20) 'ficou longe dos 24,07 ha da cobertura inteira'
}

$irl = Calcular 'IRL' $RodadaImovel 'Reserva_Legal' ''
$rIrl = if ($irl) { Resultado $irl.id } else { $null }
if ($rIrl) {
    Write-Host ("      imovel {0} ha   RL {1} ha   {2}%" -f $rIrl.areaBaseHa, $rIrl.valorHa, $rIrl.valorPct)
    $saldo = @($rIrl.detalhes | Where-Object { $_.categoria -eq 'SALDO' })[0]
    Anotar 'US#12 IRL pela uniao dos temas' (Perto $rIrl.valorHa 5.1508) "$($rIrl.valorHa) ha (somar daria 10,3015)"
    Anotar 'US#12 IRL percentual'           (Perto $rIrl.valorPct 21.4017) "$($rIrl.valorPct)%"
    Anotar 'US#12 saldo contra o minimo'    ($saldo -and $saldo.identificador -eq 'EXCEDENTE' -and (Perto $saldo.areaHa 0.3373)) "$($saldo.identificador) $($saldo.areaHa) ha"
    Anotar 'US#12 os dois temas listados'   ($rIrl.ocorrencias -eq 2) "$($rIrl.ocorrencias) detalhe(s) de RL"
}

# ---------------------------------------------------------------------
# 2. ISAP: quatro categorias disjuntas, mais uma sobreposta
# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== 2. US#24: ISAP, areas protegidas por categoria'

$geoProt = Join-Path $dir 'shp_cnuc_pol.geojson'
$texto = '{"type":"FeatureCollection","features":[' +
 '{"type":"Feature","properties":{"cd_cnuc":"UC-TESTE-001","nome_uc":"Parque Estadual de Teste","esfera":"FEDERAL","grupo":"Protecao Integral","categoria":"UNIDADE_CONSERVACAO","uf":"PR","municipio":"Coronel Domingos Soares","ha_total":0.7977},"geometry":{"type":"Polygon","coordinates":[[[-51.8557000,-26.1397000],[-51.8545000,-26.1397000],[-51.8545000,-26.1391000],[-51.8557000,-26.1391000],[-51.8557000,-26.1397000]]]}},' +
 '{"type":"Feature","properties":{"cd_cnuc":"TI-TESTE-001","nome_uc":"Terra Indigena de Teste","esfera":"FEDERAL","grupo":"Protecao Integral","categoria":"TERRA_INDIGENA","uf":"PR","municipio":"Coronel Domingos Soares","ha_total":0.7977},"geometry":{"type":"Polygon","coordinates":[[[-51.8545000,-26.1397000],[-51.8533000,-26.1397000],[-51.8533000,-26.1391000],[-51.8545000,-26.1391000],[-51.8545000,-26.1397000]]]}},' +
 '{"type":"Feature","properties":{"cd_cnuc":"QUI-TESTE-001","nome_uc":"Territorio Quilombola de Teste","esfera":"FEDERAL","grupo":"Protecao Integral","categoria":"QUILOMBOLA","uf":"PR","municipio":"Coronel Domingos Soares","ha_total":0.7977},"geometry":{"type":"Polygon","coordinates":[[[-51.8533000,-26.1397000],[-51.8521000,-26.1397000],[-51.8521000,-26.1391000],[-51.8533000,-26.1391000],[-51.8533000,-26.1397000]]]}},' +
 '{"type":"Feature","properties":{"cd_cnuc":"FP-TESTE-001","nome_uc":"Floresta Publica de Teste","esfera":"FEDERAL","grupo":"Protecao Integral","categoria":"FLORESTA_PUBLICA","uf":"PR","municipio":"Coronel Domingos Soares","ha_total":0.7977},"geometry":{"type":"Polygon","coordinates":[[[-51.8521000,-26.1397000],[-51.8509000,-26.1397000],[-51.8509000,-26.1391000],[-51.8521000,-26.1391000],[-51.8521000,-26.1397000]]]}},' +
 '{"type":"Feature","properties":{"cd_cnuc":"UC-TESTE-002","nome_uc":"Area de Protecao de Teste","esfera":"FEDERAL","grupo":"Protecao Integral","categoria":"UNIDADE_CONSERVACAO","uf":"PR","municipio":"Coronel Domingos Soares","ha_total":0.3988},"geometry":{"type":"Polygon","coordinates":[[[-51.8541000,-26.1397000],[-51.8535000,-26.1397000],[-51.8535000,-26.1391000],[-51.8541000,-26.1391000],[-51.8541000,-26.1397000]]]}}]}'
[IO.File]::WriteAllText($geoProt, $texto, [Text.UTF8Encoding]::new($false))

$prot = SubirCamada 'AREA_PROTEGIDA' 'MMA' 'Ministerio do Meio Ambiente' 'Areas protegidas e territorios especiais' $geoProt
if ($prot) {
    $isap = Calcular 'ISAP' $prot.rodada $prot.camada ''
    $rIsap = if ($isap) { Resultado $isap.id } else { $null }
    if ($rIsap) {
        Write-Host ("      total {0} ha   {1}%   {2} categoria(s)" -f $rIsap.valorHa, $rIsap.valorPct, $rIsap.ocorrencias)
        foreach ($d in $rIsap.detalhes) { Write-Host ("        [{0}] {1} -> {2} ha" -f $d.categoria, $d.identificador, $d.areaHa) }
        $soma = 0.0
        foreach ($d in $rIsap.detalhes) { $soma += [double]$d.areaHa }
        $uc = @($rIsap.detalhes | Where-Object { $_.identificador -eq 'UNIDADE_CONSERVACAO' })[0]
        Anotar 'US#24 total pelo dissolvido'   (Perto $rIsap.valorHa 3.1907) "$($rIsap.valorHa) ha (esperado 3,1907)"
        Anotar 'US#24 quatro categorias'       ($rIsap.ocorrencias -eq 4) "$($rIsap.ocorrencias) categoria(s)"
        Anotar 'US#24 UC dissolvida na categoria' ($uc -and (Perto $uc.areaHa 1.1965)) "UC $(if ($uc) { $uc.areaHa }) ha (esperado 1,1965)"
        Anotar 'US#24 soma passa do total'     ($soma -gt $rIsap.valorHa) ("soma {0:N4} > total {1}" -f $soma, $rIsap.valorHa)
    }
}

# ---------------------------------------------------------------------
# 3. IDesmat: tres marcos e o ano atravessado
# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== 3. US#25: IDesmat, os tres marcos'

$geoDes = Join-Path $dir 'yearly_deforestation.geojson'
$texto = '{"type":"FeatureCollection","features":[' +
 '{"type":"Feature","properties":{"class_name":"d2005","year":2005,"area_km":0.006647},"geometry":{"type":"Polygon","coordinates":[[[-51.8557000,-26.1391000],[-51.8547000,-26.1391000],[-51.8547000,-26.1385000],[-51.8557000,-26.1385000],[-51.8557000,-26.1391000]]]}},' +
 '{"type":"Feature","properties":{"class_name":"d2015","year":2015,"area_km":0.006647},"geometry":{"type":"Polygon","coordinates":[[[-51.8547000,-26.1391000],[-51.8537000,-26.1391000],[-51.8537000,-26.1385000],[-51.8547000,-26.1385000],[-51.8547000,-26.1391000]]]}},' +
 '{"type":"Feature","properties":{"class_name":"d2021","year":2021,"area_km":0.006647},"geometry":{"type":"Polygon","coordinates":[[[-51.8537000,-26.1391000],[-51.8527000,-26.1391000],[-51.8527000,-26.1385000],[-51.8537000,-26.1385000],[-51.8537000,-26.1391000]]]}},' +
 '{"type":"Feature","properties":{"class_name":"d2022","year":2022,"area_km":0.006647},"geometry":{"type":"Polygon","coordinates":[[[-51.8527000,-26.1391000],[-51.8517000,-26.1391000],[-51.8517000,-26.1385000],[-51.8527000,-26.1385000],[-51.8527000,-26.1391000]]]}}]}'
[IO.File]::WriteAllText($geoDes, $texto, [Text.UTF8Encoding]::new($false))

$desm = SubirCamada 'DESMATAMENTO' 'INPE' 'Instituto Nacional de Pesquisas Espaciais' 'Desmatamento PRODES' $geoDes
if ($desm) {
    $ides = Calcular 'IDESMAT' $desm.rodada $desm.camada ''
    $rIdes = if ($ides) { Resultado $ides.id } else { $null }
    if ($rIdes) {
        foreach ($d in $rIdes.detalhes) { Write-Host ("        [{0}] {1} -> {2} ha" -f $d.categoria, $d.identificador, $d.areaHa) }
        $m08 = @($rIdes.detalhes | Where-Object { $_.categoria -eq 'MARCO' -and $_.identificador -eq 'marco_codigo_florestal' })[0]
        $m19 = @($rIdes.detalhes | Where-Object { $_.categoria -eq 'MARCO' -and $_.identificador -eq 'marco_2019' })[0]
        $m20 = @($rIdes.detalhes | Where-Object { $_.categoria -eq 'MARCO' -and $_.identificador -eq 'marco_2020' })[0]
        $par = @($rIdes.detalhes | Where-Object { $_.categoria -eq 'MARCO_PARCIAL' })
        Anotar 'US#25 marco 2008 pega 2015+2021+2022' ($m08 -and (Perto $m08.areaHa 1.9942)) "$(if ($m08) { $m08.areaHa }) ha (esperado 1,9942)"
        Anotar 'US#25 marco 2019 pega 2021+2022'      ($m19 -and (Perto $m19.areaHa 1.3295)) "$(if ($m19) { $m19.areaHa }) ha (esperado 1,3295)"
        Anotar 'US#25 marco 2020 pega so 2022'        ($m20 -and (Perto $m20.areaHa 0.6647)) "$(if ($m20) { $m20.areaHa }) ha (esperado 0,6647)"
        Anotar 'US#25 2005 ficou fora dos tres'       ($m08 -and $m08.areaHa -lt 2.5) 'nenhum marco alcancou 2,6589 ha'
        Anotar 'US#25 ano atravessado separado'       ($par.Count -eq 1 -and (Perto $par[0].areaHa 0.6647)) "$($par.Count) parcial, $(if ($par.Count) { $par[0].areaHa }) ha"
        Anotar 'US#25 valor principal e o de 2008'    (Perto $rIdes.valorHa 1.9942) "$($rIdes.valorHa) ha"
    }
}

# ---------------------------------------------------------------------
# 4. IFC: contagem, recorte espacial e periodo
# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== 4. US#26: IFC, focos por mil hectares'

$csvFocos = Join-Path $dir 'focos.csv'
$linhas = @(
 'id_bdq,lat,lon,data_pas,estado,municipio,bioma',
 'FOCO-D1,-26.139400,-51.855300,2026-01-15 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D2,-26.139400,-51.854700,2026-02-20 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D3,-26.139400,-51.854100,2026-03-11 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D4,-26.139400,-51.853500,2026-04-05 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D5,-26.139400,-51.852900,2026-08-19 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D6,-26.139400,-51.852300,2026-09-23 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-D7,-26.139400,-51.851700,2026-10-30 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-FORA-1,-26.150000,-51.870000,2026-03-01 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica',
 'FOCO-FORA-2,-26.149500,-51.869000,2026-09-01 12:00:00,PARANA,Coronel Domingos Soares,Mata Atlantica')
[IO.File]::WriteAllText($csvFocos, ([string]::Join("`r`n", $linhas)), [Text.UTF8Encoding]::new($false))

$foco = SubirCamada 'FOCO_CALOR' 'INPE' 'Instituto Nacional de Pesquisas Espaciais' 'Focos de calor Queimadas' $csvFocos
if ($foco) {
    $ifc = Calcular 'IFC' $foco.rodada $foco.camada ''
    $rIfc = if ($ifc) { Resultado $ifc.id } else { $null }
    if ($rIfc) {
        Write-Host ("      {0} foco(s) dentro   densidade {1} por mil ha" -f $rIfc.ocorrencias, $rIfc.valorPct)
        Anotar 'US#26 so os focos de dentro'  ($rIfc.ocorrencias -eq 7) "$($rIfc.ocorrencias) foco(s), os 2 de fora ficaram fora"
        Anotar 'US#26 densidade por mil ha'   (Perto $rIfc.valorPct 290.8511) "$($rIfc.valorPct) (esperado 290,85)"
        Anotar 'US#26 densidade passa de 100' ($rIfc.valorPct -gt 100) 'e a qualidade aprovou mesmo assim'
    }
    $ifcP = Calcular 'IFC' $foco.rodada $foco.camada ',"de":"2026-01-01","ate":"2026-06-30"'
    $rIfcP = if ($ifcP) { Resultado $ifcP.id } else { $null }
    if ($rIfcP) {
        Write-Host ("      no periodo: {0} foco(s)   densidade {1}" -f $rIfcP.ocorrencias, $rIfcP.valorPct)
        Anotar 'US#26 recorte de periodo' ($rIfcP.ocorrencias -eq 4) "$($rIfcP.ocorrencias) foco(s) no primeiro semestre"
    }
}

# ---------------------------------------------------------------------
# 5. A qualidade dos cinco
# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== 5. US#15: a qualidade aprova os cinco'
foreach ($v in @($icv, $irl, $isap, $ides, $ifc)) {
    if ($v) {
        $q = Ler "$Base/versoes/$($v.id)/qualidade"
        Write-Host ("    versao {0} {1,-8} aprovada={2}  {3}" -f $v.id, $v.indicador, $q.aprovada, $q.veredito)
        Anotar "US#15 qualidade aprovou o $($v.indicador)" ($q.aprovada -eq $true) $q.veredito
    }
}

# ---------------------------------------------------------------------
Write-Host ''
Write-Host '=== veredito do marco 8'
$falhou = 0
foreach ($i in $itens) {
    $marca = if ($i.ok) { 'ok ' } else { 'FALHOU' }
    if (-not $i.ok) { $falhou++ }
    Write-Host ("    {0}  {1,-42} {2}" -f $marca, $i.nome, $i.valor)
}
Write-Host ''
if ($falhou -eq 0) { Write-Host '  MARCO 8 fechou: cinco indicadores medindo pelo dissolvido, com os tres marcos do PRODES e o periodo dos focos.' }
if ($falhou -gt 0) { Write-Host "  MARCO 8 NAO fechou: $falhou item(ns) falharam." }