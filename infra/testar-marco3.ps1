# Prova do marco 3: US#01 (medida unica), US#32 (dissolve) e US#09
# (recorte pelo Parana e registro das transformacoes).
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-marco3.ps1 -Municipios 'C:\...\PR_Municipios_2025.zip' -PacoteCar 'C:\...\PR-4106456-....zip'
#
# O caminho: trata os 399 municipios do IBGE, dissolve em limite do
# Parana, e so entao trata o CAR e um GeoJSON de teste -- que e quando o
# recorte passa a valer. A ordem importa: o limite tem que existir antes
# do que vai ser recortado.
#
# ATENCAO: os municipios tem 1.005.363 vertices. O tratamento e o
# dissolve levam MINUTOS. Nao e travamento.

param(
    [string]$Base = 'http://localhost:8080/api/v1',
    [Parameter(Mandatory=$true)][string]$Municipios,
    [string]$PacoteCar = ''
)

if (-not $env:TOKEN) { Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1 primeiro'; return }
if (-not (Test-Path $Municipios)) { Write-Host "NAO achei $Municipios"; return }

$dir = Join-Path $env:TEMP 'georural-m3'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'resposta.json'

function Chamar($metodo, $url, $corpoJson) {
    $a = @('-s','-o',$resp,'-w','%{http_code}','-X',$metodo,$url,'-H',"Authorization: Bearer $env:TOKEN")
    if ($corpoJson) {
        $arq = Join-Path $dir 'corpo.json'
        [IO.File]::WriteAllText($arq, $corpoJson, [Text.UTF8Encoding]::new($false))
        $a += @('-H','Content-Type: application/json','--data-binary',"@$arq")
    }
    $status = (& curl.exe @a)
    $texto = Get-Content $resp -Raw -EA SilentlyContinue
    try { $j = $texto | ConvertFrom-Json } catch { $j = $null }
    return @{ status = $status; corpo = $j; texto = $texto }
}
function Ler($url) { return (Chamar GET $url $null).corpo }

function Processar($arquivoId) {
    $r = Chamar POST "$Base/arquivos/$arquivoId/processar" $null
    if (-not $r.corpo.rodada -and $r.texto -match 'rodada (georural-c\d+-a\d+) aberta') {
        Chamar POST "$Base/rodadas/$($Matches[1])/encerrar" $null | Out-Null
        $r = Chamar POST "$Base/arquivos/$arquivoId/processar" $null
    }
    return $r
}

function Enviar($conjuntoId, $caminho, $competencia) {
    $s = (& curl.exe -s -o $resp -w '%{http_code}' -X POST `
        "$Base/conjuntos/$conjuntoId/arquivos" -H "Authorization: Bearer $env:TOKEN" `
        -F "competencia=$competencia" -F "arquivos=@$caminho")
    $j = (Get-Content $resp -Raw | ConvertFrom-Json)
    if (-not $j.arquivos) { Write-Host "    envio falhou (HTTP $s): $(Get-Content $resp -Raw)"; return $null }
    $p = $j.arquivos[0]
    Write-Host "    $($p.nomeArquivo): $($p.situacao)"
    if ($p.arquivoId) { return $p.arquivoId } else { return $p.arquivoExistenteId }
}

function Etapa($rodada, $nome) {
    $r = Chamar POST "$Base/rodadas/$rodada/etapas/$nome/reexecutar" $null
    if ($r.status -ne '200') { Write-Host "    HTTP $($r.status): $($r.texto)"; return $null }
    foreach ($e in $r.corpo.etapas) { if ($e.nome -eq $nome) { return $e } }
    return $null
}

function Conjunto($codigoTipo, $siglaFonte, $nomeFonte, $urlFonte, $nomeConjunto) {
    $tipos = @((Ler "$Base/tipos-conjunto").itens)
    $tipo = ($tipos | Where-Object { $_.codigo -eq $codigoTipo } | Select-Object -First 1)
    if (-not $tipo) { Write-Host "  NAO achei o tipo $codigoTipo"; return $null }

    $conjuntos = @((Ler "$Base/conjuntos").itens)
    $alvo = ($conjuntos | Where-Object { $_.tipoCodigo -eq $codigoTipo } | Select-Object -First 1)
    if ($alvo) { return $alvo }

    $fontes = @((Ler "$Base/fontes").itens)
    $fonte = ($fontes | Where-Object { $_.sigla -eq $siglaFonte } | Select-Object -First 1)
    if (-not $fonte) {
        $r = Chamar POST "$Base/fontes" ('{"nome":"' + $nomeFonte + '","sigla":"' + $siglaFonte + '","esfera":"FEDERAL","url":"' + $urlFonte + '"}')
        if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  fonte: $($r.texto)"; return $null }
        $fonte = $r.corpo
    }
    $corpo = '{"fonteId":' + $fonte.id + ',"tipoId":' + $tipo.id + ',"nome":"' + $nomeConjunto + '","srs":4674,"cobertura":"ESTADUAL","periodicidade":"ANUAL","formaEntrada":"UPLOAD"}'
    $r = Chamar POST "$Base/conjuntos" $corpo
    if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  conjunto: $($r.texto)"; return $null }
    return $r.corpo
}

$comp = (Get-Date).ToString('yyyy-MM')
$marca = (Get-Date).Ticks

# ---------------------------------------------------------------------
# 1. os 399 municipios do IBGE -> zona tratada
# ---------------------------------------------------------------------
Write-Host '=== 1. municipios do Parana (IBGE)'
$cMun = Conjunto 'MUNICIPIO' 'IBGE' 'Instituto Brasileiro de Geografia e Estatistica' 'https://www.ibge.gov.br' 'Malha municipal - Parana'
if (-not $cMun.id) { Write-Host '  sem conjunto de municipios -- paro aqui'; return }
Write-Host "  conjunto id=$($cMun.id)"

$idMun = Enviar $cMun.id $Municipios $comp
if (-not $idMun) { return }
$r = Processar $idMun
$rodadaMun = $r.corpo.rodada
if (-not $rodadaMun) { Write-Host "  processar falhou: $($r.texto)"; return }
Write-Host "  rodada $rodadaMun"

# a validacao aqui prova a V014: a camada do arquivo chama
# PR_Municipios_2025 e o esquema espera "Municipios"
Write-Host '  --- VALIDACAO (prova o apelido de camada da V014)'
$eV = Etapa $rodadaMun 'VALIDACAO'
$camadaReconhecida = $false
if ($eV) {
    Write-Host "      $($eV.situacao): $($eV.mensagem)"
    foreach ($c in $eV.resultado.camadas) {
        Write-Host "      camada $($c.camada) [$($c.formato)] srs=$($c.srs) registros=$($c.registros)"
        if ($c.camada -like '*Municipios*') { $camadaReconhecida = $true }
    }
    if ($eV.resultado.porRegra.CAMADA_AUSENTE) { $camadaReconhecida = $false }
}

Write-Host '  --- TRATAMENTO (demora: 1 milhao de vertices)'
$eT = Etapa $rodadaMun 'TRATAMENTO'
$feicoesMun = 0
if ($eT) {
    Write-Host "      $($eT.situacao): $($eT.mensagem)"
    $feicoesMun = [int]$eT.resultado.gravadas
    Write-Host "      limite no momento do tratamento: $($eT.resultado.limite)"
    foreach ($c in $eT.resultado.camadasTratadas) {
        Write-Host ("      camada {0}: {1} feicoes, {2} ha, dissolvido {3} ha" -f $c.camada, $c.feicoes, $c.areaHa, $c.areaDissolvidaHa)
    }
}

# ---------------------------------------------------------------------
# 2. o limite do Parana, dissolvendo os municipios
# ---------------------------------------------------------------------
Write-Host '=== 2. construindo o limite do Parana a partir do dissolve'
$r = Chamar POST "$Base/rodadas/$rodadaMun/limite?codigo=PR&nome=Parana" $null
$limite = $r.corpo
Write-Host "  HTTP $($r.status)"
if (-not $limite.areaHa) { Write-Host "  $($r.texto)"; }
else { Write-Host ("  limite PR: {0} ha de {1} feicoes dissolvidas" -f $limite.areaHa, $limite.feicoes) }

# ---------------------------------------------------------------------
# 3. GeoJSON de teste: dentro, a cavalo na fronteira, e fora
# ---------------------------------------------------------------------
Write-Host '=== 3. recorte pelo limite (US#09)'
$tipoGeo = (@((Ler "$Base/tipos-conjunto").itens) | Where-Object { $_.formatos -contains 'GEOJSON' } | Select-Object -First 1)
$desfechos = $null
if (-not $tipoGeo) {
    Write-Host '  nenhum tipo aceita GEOJSON -- pulando a prova do recorte'
} else {
    Write-Host "  usando o tipo $($tipoGeo.codigo), que aceita GEOJSON"
    $cGeo = Conjunto $tipoGeo.codigo 'IBAMA' 'Instituto Brasileiro do Meio Ambiente' 'https://dadosabertos.ibama.gov.br' 'Teste de recorte'
    if ($cGeo.id) {
        $geo = Join-Path $dir 'recorte.geojson'
        $texto = '{"type":"FeatureCollection","features":[' +
          '{"type":"Feature","properties":{"num_tad":"DENTRO-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-49.35,-25.45],[-49.25,-25.45],[-49.25,-25.35],[-49.35,-25.35],[-49.35,-25.45]]]}},' +
          '{"type":"Feature","properties":{"num_tad":"ACAVALO-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-55.50,-24.60],[-54.00,-24.60],[-54.00,-24.40],[-55.50,-24.40],[-55.50,-24.60]]]}},' +
          '{"type":"Feature","properties":{"num_tad":"FORA-' + $marca + '"},"geometry":{"type":"Polygon","coordinates":[[[-46.20,-25.20],[-45.80,-25.20],[-45.80,-24.80],[-46.20,-24.80],[-46.20,-25.20]]]}}]}'
        [IO.File]::WriteAllText($geo, $texto, [Text.UTF8Encoding]::new($false))

        $idGeo = Enviar $cGeo.id $geo $comp
        if ($idGeo) {
            $r = Processar $idGeo
            $rodadaGeo = $r.corpo.rodada
            if ($rodadaGeo) {
                $eG = Etapa $rodadaGeo 'TRATAMENTO'
                if ($eG) {
                    Write-Host "      $($eG.situacao): $($eG.mensagem)"
                    $desfechos = $eG.resultado.porDesfecho
                    $eG.resultado.porDesfecho.PSObject.Properties | ForEach-Object { Write-Host "      $($_.Name) = $($_.Value)" }
                    foreach ($c in $eG.resultado.camadasTratadas) {
                        Write-Host ("      camada {0}: {1} feicoes, {2} ha, {3} recortada(s)" -f $c.camada, $c.feicoes, $c.areaHa, $c.recortadas)
                    }
                }
            }
        }
    }
}

# ---------------------------------------------------------------------
# 4. o CAR real: a area medida contra a area que o DBF declara
# ---------------------------------------------------------------------
$areaCar = $null
if ($PacoteCar -and (Test-Path $PacoteCar)) {
    Write-Host '=== 4. o CAR real de Coronel Domingos Soares'
    $cCar = Conjunto 'IMOVEL_RURAL' 'SICAR' 'Sistema Nacional de Cadastro Ambiental Rural' 'https://consultapublica.car.gov.br' 'Imoveis rurais - CAR'
    if ($cCar.id) {
        $idCar = Enviar $cCar.id $PacoteCar $comp
        if ($idCar) {
            $r = Processar $idCar
            if ($r.corpo.rodada) {
                $eC = Etapa $r.corpo.rodada 'TRATAMENTO'
                if ($eC) {
                    Write-Host "      $($eC.situacao): $($eC.mensagem)"
                    foreach ($c in $eC.resultado.camadasTratadas) {
                        Write-Host ("      camada {0}: {1} feicoes, {2} ha, {3} recortada(s)" -f $c.camada, $c.feicoes, $c.areaHa, $c.recortadas)
                        if ($c.camada -eq 'Area_do_Imovel') { $areaCar = $c.areaHa }
                    }
                }
            }
        }
    }
} else {
    Write-Host '=== 4. CAR: pulado (passe -PacoteCar para incluir)'
}

# ---------------------------------------------------------------------
# 5. as transformacoes registradas (US#09)
# ---------------------------------------------------------------------
Write-Host '=== 5. transformacoes registradas na rodada dos municipios'
$t = Ler "$Base/rodadas/$rodadaMun/tratamento"
foreach ($x in $t.transformacoes) {
    Write-Host ("    {0}. {1} {2} -- entrou {3}, saiu {4}" -f $x.ordem, $x.tipo, $x.camada, $x.entrou, $x.saiu)
    Write-Host "       $($x.detalhe)"
}

Write-Host '=== trajetoria do arquivo dos municipios'
$d = Ler "$Base/arquivos/$idMun"
Write-Host "    zonaAtual=$($d.zonaAtual)"
foreach ($m in $d.trajetoria) { Write-Host "    $($m.zona)  $($m.detalhe)" }

# ---------------------------------------------------------------------
# 6. veredito
# ---------------------------------------------------------------------
function Conferir($nome, $ok, $visto) {
    Write-Host ("    {0} {1,-40} {2}" -f $(if ($ok) { 'ok ' } else { 'FALHOU' }), $nome, $visto)
    return $ok
}
function Perto($valor, $alvo, $pct) {
    if (-not $valor) { return $false }
    return ([math]::Abs($valor - $alvo) / $alvo * 100) -le $pct
}

Write-Host ''
Write-Host '=== veredito do marco 3'
$tudo = @(
  (Conferir 'camada reconhecida pelo apelido (V014)' $camadaReconhecida "PR_Municipios_2025 -> Municipios"),
  (Conferir 'municipios na zona tratada'             ($feicoesMun -eq 399) "$feicoesMun (esperado 399)"),
  (Conferir 'area do limite do Parana'               (Perto $limite.areaHa 19929357 0.5) "$($limite.areaHa) ha (esperado ~19.929.357)"),
  (Conferir 'feicoes dissolvidas no limite'          ($limite.feicoes -eq 399) "$($limite.feicoes)"),
  (Conferir 'zona atual do arquivo'                  ($d.zonaAtual -eq 'TRATADA') "$($d.zonaAtual)"),
  (Conferir 'transformacoes registradas'             ($t.transformacoes.Count -ge 2) "$($t.transformacoes.Count)")
)
if ($desfechos) {
    $tudo += (Conferir 'poligono dentro do PR: gravado'      ($desfechos.GRAVADA -eq 1)        "GRAVADA=$($desfechos.GRAVADA)")
    $tudo += (Conferir 'poligono a cavalo: recortado'        ($desfechos.RECORTADA -eq 1)      "RECORTADA=$($desfechos.RECORTADA)")
    $tudo += (Conferir 'poligono no mar: fora do limite'     ($desfechos.FORA_DO_LIMITE -eq 1) "FORA_DO_LIMITE=$($desfechos.FORA_DO_LIMITE)")
}
if ($areaCar) {
    $declarada = 24.0524
    $dif = [math]::Round(($areaCar - $declarada) / $declarada * 100, 3)
    Write-Host ("    --  CAR: medido {0} ha, o DBF declara {1} ha, diferenca {2}%" -f $areaCar, $declarada, $dif)
    Write-Host '        A diferenca e o achado, nao o erro: a area declarada pela fonte'
    Write-Host '        nao bate com a geometria da propria fonte. E por isso que a US#01 mede.'
}
Write-Host ''
if ($tudo -contains $false) { Write-Host '  MARCO 3 NAO fechou -- veja as linhas FALHOU' }
else { Write-Host '  MARCO 3 fechou: mediu, dissolveu, recortou e registrou cada transformacao.' }