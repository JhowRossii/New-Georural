# Prova da US#08: validacao e quarentena.
#
# Monta um CSV de focos de calor com defeitos DE PROPOSITO, iguais aos
# que o shapefile oficial do IBAMA tem de verdade: latitude e longitude
# trocadas, sinal da latitude perdido, coordenada zerada. A quarentena
# tem que nao so reprovar, mas DIZER qual e o caso -- e nao inventar
# diagnostico quando nao da para diagnosticar.
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-us08.ps1
#
# Para validar tambem o pacote real do CAR (shapefile), passe o caminho:
#   ..\infra\testar-us08.ps1 -PacoteCar 'C:\caminho\PR-4106456-....zip'

param(
    [string]$Base = 'http://localhost:8080/api/v1',
    [string]$PacoteCar = ''
)

if (-not $env:TOKEN) {
    Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1 primeiro'
    return
}

$dir = Join-Path $env:TEMP 'georural-us08'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'resposta.json'

function Chamar($metodo, $url, $corpoJson) {
    $a = @('-s', '-o', $resp, '-w', '%{http_code}', '-X', $metodo, $url,
           '-H', "Authorization: Bearer $env:TOKEN")
    if ($corpoJson) {
        $arq = Join-Path $dir 'corpo.json'
        [IO.File]::WriteAllText($arq, $corpoJson, [Text.UTF8Encoding]::new($false))
        $a += @('-H', 'Content-Type: application/json', '--data-binary', "@$arq")
    }
    $status = (& curl.exe @a)
    $texto = Get-Content $resp -Raw -EA SilentlyContinue
    try { $j = $texto | ConvertFrom-Json } catch { $j = $null }
    return @{ status = $status; corpo = $j; texto = $texto }
}

function Ler($url) {
    $r = Chamar GET $url $null
    return $r.corpo
}

# O conjunto aceita uma rodada aberta por vez. A rodada da execucao
# anterior fica aberta; a mensagem de conflito nomeia qual e, entao da
# para encerra-la e repetir em vez de pedir limpeza na mao.
function Processar($arquivoId) {
    $r = Chamar POST "$Base/arquivos/$arquivoId/processar" $null
    if (-not $r.corpo.rodada -and $r.texto -match 'rodada (georural-c\d+-a\d+) aberta') {
        $velha = $Matches[1]
        Write-Host "    rodada $velha ficou aberta da execucao anterior -- encerrando"
        Chamar POST "$Base/rodadas/$velha/encerrar" $null | Out-Null
        $r = Chamar POST "$Base/arquivos/$arquivoId/processar" $null
    }
    return $r
}

# ---------------------------------------------------------------------
# 1. garantir fonte e conjunto do tipo FOCO_CALOR
# ---------------------------------------------------------------------
Write-Host '=== preparando fonte e conjunto de teste'

$tipos = @((Ler "$Base/tipos-conjunto").itens)
$tipoFoco = ($tipos | Where-Object { $_.codigo -eq 'FOCO_CALOR' } | Select-Object -First 1)
$tipoImovel = ($tipos | Where-Object { $_.codigo -eq 'IMOVEL_RURAL' } | Select-Object -First 1)
if (-not $tipoFoco) { Write-Host 'NAO achei o tipo FOCO_CALOR'; return }

$fontes = @((Ler "$Base/fontes").itens)
$inpe = ($fontes | Where-Object { $_.sigla -eq 'INPE' } | Select-Object -First 1)
if (-not $inpe) {
    $r = Chamar POST "$Base/fontes" '{"nome":"Instituto Nacional de Pesquisas Espaciais","sigla":"INPE","esfera":"FEDERAL","url":"https://terrabrasilis.dpi.inpe.br"}'
    Write-Host "  fonte INPE criada: HTTP $($r.status)"
    if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  $($r.texto)"; return }
    $inpe = $r.corpo
}
Write-Host "  fonte: id=$($inpe.id) $($inpe.sigla)"

$conjuntos = @((Ler "$Base/conjuntos").itens)
$alvoFoco = ($conjuntos | Where-Object { $_.tipoCodigo -eq 'FOCO_CALOR' } | Select-Object -First 1)
if (-not $alvoFoco) {
    $corpo = '{"fonteId":' + $inpe.id + ',"tipoId":' + $tipoFoco.id + ',"nome":"Focos de calor - Parana","srs":4674,"cobertura":"ESTADUAL","periodicidade":"DIARIA","formaEntrada":"UPLOAD"}'
    $r = Chamar POST "$Base/conjuntos" $corpo
    Write-Host "  conjunto de focos criado: HTTP $($r.status)"
    if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  $($r.texto)"; return }
    $alvoFoco = $r.corpo
}
if (-not $alvoFoco.id) { Write-Host '  sem conjunto de focos -- paro aqui'; return }
Write-Host "  conjunto: id=$($alvoFoco.id) $($alvoFoco.nome)"

# ---------------------------------------------------------------------
# 2. o CSV com defeitos de proposito
#
# 9 registros: 2 bons e 7 com defeito. O cabecalho e o da fonte real
# (focos_br_pr_ref_2024.csv), com foco_id e pais, que o esquema nao
# declara -- reprovar por coluna a mais seria reprovar dado correto.
# A unicidade entre execucoes vem do foco_id, que nao e validado: linha
# de comentario nao serve, porque CSV nao tem comentario e o leitor
# conta a linha como registro, e com razao.
# ---------------------------------------------------------------------
$csv = Join-Path $dir 'focos_teste.csv'
$marca = (Get-Date).Ticks
$linhas = @(
  'id_bdq,foco_id,lat,lon,data_pas,pais,estado,municipio,bioma',
  # 1 e 2: boas, com espaco em volta como a fonte real entrega
  " 1001 ,a$marca-1,  -25.891960 ,  -48.580460 ,2024-01-02 17:02:00,Brasil,PARANA,GUARATUBA,Mata Atlantica",
  " 1002 ,a$marca-2,  -25.511230 ,  -48.525110 ,2024-01-02 17:02:00,Brasil,PARANA,PARANAGUA,Mata Atlantica",
  # 3: lat e lon trocadas -- Sao Miguel das Missoes RS, no IBAMA
  "1003,b$marca-1,-48.580460,-25.891960,2024-01-03 17:02:00,Brasil,PARANA,CURITIBA,Mata Atlantica",
  # 4: latitude positiva no hemisferio sul -- Pacatuba SE, no IBAMA
  "1004,c$marca-1,25.891960,-48.580460,2024-01-04 17:02:00,Brasil,PARANA,LONDRINA,Mata Atlantica",
  # 5: longitude zerada -- Cachoeiro de Itapemirim ES, no IBAMA
  "1005,d$marca-1,-25.891960,0,2024-01-05 17:02:00,Brasil,PARANA,MARINGA,Mata Atlantica",
  # 6: trocadas E com o sinal perdido
  "1006,e$marca-1,45.0,10.0,2024-01-06 17:02:00,Brasil,PARANA,CASCAVEL,Mata Atlantica",
  # 7: fora do Brasil e INDIAGNOSTICAVEL -- nenhuma inversao traz o
  #    ponto para dentro. Tem que reprovar SEM diagnostico: inventar
  #    um aqui seria pior do que nao ter nenhum.
  "1007,f$marca-1,60.0,-120.0,2024-01-07 17:02:00,Brasil,PARANA,TOLEDO,Mata Atlantica",
  # 8: municipio obrigatorio vazio
  "1008,g$marca-1,-25.5,-49.3,2024-01-08 17:02:00,Brasil,PARANA,,Mata Atlantica",
  # 9: latitude que nao e numero
  "1009,h$marca-1,abc,-49.3,2024-01-09 17:02:00,Brasil,PARANA,PONTA GROSSA,Mata Atlantica"
)
[IO.File]::WriteAllLines($csv, $linhas, [Text.UTF8Encoding]::new($false))
Write-Host '=== CSV montado: 9 registros, 7 com defeito de proposito'

# ---------------------------------------------------------------------
# 3. enviar, processar e validar
# ---------------------------------------------------------------------
$comp = (Get-Date).ToString('yyyy-MM')

$status = (& curl.exe -s -o $resp -w '%{http_code}' -X POST `
    "$Base/conjuntos/$($alvoFoco.id)/arquivos" -H "Authorization: Bearer $env:TOKEN" `
    -F "competencia=$comp" -F "arquivos=@$csv")
$envio = (Get-Content $resp -Raw | ConvertFrom-Json)
Write-Host "--- envio -> HTTP $status"
foreach ($x in $envio.arquivos) {
    Write-Host "    $($x.nomeArquivo): $($x.situacao)  id=$($x.arquivoId)$($x.arquivoExistenteId)"
}
if (-not $envio.arquivos) { Write-Host "  o envio falhou: $(Get-Content $resp -Raw)"; return }
$primeiro = $envio.arquivos[0]
$arquivoId = if ($primeiro.arquivoId) { $primeiro.arquivoId } else { $primeiro.arquivoExistenteId }
if (-not $arquivoId) { Write-Host '  nao consegui o id do arquivo'; return }

$r = Processar $arquivoId
$rodada = $r.corpo.rodada
Write-Host "--- processar -> HTTP $($r.status)   rodada $rodada"
if (-not $rodada) { Write-Host "    $($r.texto)"; return }

$r = Chamar POST "$Base/rodadas/$rodada/etapas/VALIDACAO/reexecutar" $null
Write-Host "--- validar -> HTTP $($r.status)"
$situacao = ''; $aprovados = -1; $reprovados = -1; $registros = -1
foreach ($e in $r.corpo.etapas) {
    if ($e.nome -eq 'VALIDACAO') {
        $situacao = $e.situacao
        Write-Host "    etapa VALIDACAO t$($e.tentativa): $($e.situacao)"
        Write-Host "       $($e.mensagem)"
        if ($e.resultado) {
            $aprovados = $e.resultado.aprovados
            $reprovados = $e.resultado.reprovados
            Write-Host "       aprovados=$aprovados reprovados=$reprovados completo=$($e.resultado.completo)"
            if ($e.resultado.porRegra) {
                Write-Host '       por regra:'
                $e.resultado.porRegra.PSObject.Properties | ForEach-Object { Write-Host "         $($_.Name) = $($_.Value)" }
            }
            foreach ($c in $e.resultado.camadas) {
                $registros = $c.registros
                Write-Host "       camada $($c.camada) [$($c.formato)] srs=$($c.srs) registros=$($c.registros)"
            }
        }
    }
}

# ---------------------------------------------------------------------
# 4. a quarentena, com o diagnostico
# ---------------------------------------------------------------------
Write-Host '=== quarentena da rodada (US#08.6)'
$q = Ler "$Base/rodadas/$rodada/quarentena?tamanho=50"
Write-Host "    envelope: totalItens $($q.totalItens)  totalPaginas $($q.totalPaginas)"
$comDiagnostico = @()
foreach ($linha in $q.itens) {
    Write-Host "    linha $($linha.linha) [$($linha.regra)] campo=$($linha.campo) valor=$($linha.valor)"
    Write-Host "       motivo: $($linha.motivo)"
    if ($linha.diagnostico) {
        Write-Host "       DIAGNOSTICO: $($linha.diagnostico)"
        $comDiagnostico += $linha.linha
    }
}
$comDiagnostico = @($comDiagnostico | Sort-Object -Unique)

Write-Host '=== quarentena pelo arquivo (mesma coisa, outro caminho)'
$q2 = Ler "$Base/arquivos/$arquivoId/quarentena?tamanho=5"
Write-Host "    envelope: totalItens $($q2.totalItens)"

Write-Host '=== trajetoria do arquivo: tem que ter passado pela QUARENTENA'
$d = Ler "$Base/arquivos/$arquivoId"
Write-Host "    zonaAtual=$($d.zonaAtual)"
foreach ($m in $d.trajetoria) { Write-Host "    $($m.zona)  $($m.detalhe)" }

# ---------------------------------------------------------------------
# 5. o veredito, conferido aqui para nao depender de olho
# ---------------------------------------------------------------------
function Conferir($nome, $obtido, $esperado) {
    $ok = "$obtido" -eq "$esperado"
    Write-Host ("    {0} {1,-34} obtido={2,-14} esperado={3}" -f
        $(if ($ok) { 'ok ' } else { 'FALHOU' }), $nome, $obtido, $esperado)
    return $ok
}

Write-Host ''
Write-Host '=== veredito da US#08'
$tudo = @(
  (Conferir 'situacao da etapa'        $situacao                      'COM_RESSALVA'),
  (Conferir 'registros lidos no CSV'   $registros                     9),
  (Conferir 'registros aprovados'      $aprovados                     2),
  (Conferir 'reprovacoes'              $reprovados                    15),
  (Conferir 'itens na quarentena'      $q.totalItens                  15),
  (Conferir 'linhas com diagnostico'   ($comDiagnostico -join ',')    '3,4,6'),
  (Conferir 'zona atual do arquivo'    $d.zonaAtual                   'QUARENTENA')
)
if ($tudo -contains $false) {
    Write-Host '  US#08 NAO fechou -- veja as linhas FALHOU acima'
} else {
    Write-Host '  US#08 fechou: reprovou o que tinha de reprovar, diagnosticou os 3 casos'
    Write-Host '  diagnosticaveis e NAO inventou diagnostico na linha 7, que nao tem.'
}

# ---------------------------------------------------------------------
# 6. opcional: o pacote real do CAR
# ---------------------------------------------------------------------
if (-not $PacoteCar) {
    Write-Host ''
    Write-Host '=== pacote do CAR: pulado. Para incluir, rode com -PacoteCar "C:\caminho\PR-....zip"'
    return
}
if (-not (Test-Path $PacoteCar)) { Write-Host "NAO achei $PacoteCar"; return }

Write-Host ''
Write-Host '=== agora o pacote REAL do CAR (shapefile, zip dentro de zip)'

$alvoImovel = ($conjuntos | Where-Object { $_.tipoCodigo -eq 'IMOVEL_RURAL' } | Select-Object -First 1)
if (-not $alvoImovel) {
    $sicar = ($fontes | Where-Object { $_.sigla -eq 'SICAR' } | Select-Object -First 1)
    if (-not $sicar) {
        $r = Chamar POST "$Base/fontes" '{"nome":"Sistema Nacional de Cadastro Ambiental Rural","sigla":"SICAR","esfera":"FEDERAL","url":"https://consultapublica.car.gov.br"}'
        $sicar = $r.corpo
        Write-Host "  fonte SICAR criada: HTTP $($r.status)"
    }
    $corpo = '{"fonteId":' + $sicar.id + ',"tipoId":' + $tipoImovel.id + ',"nome":"Imoveis rurais - CAR","srs":4674,"cobertura":"ESTADUAL","periodicidade":"SOB_DEMANDA","formaEntrada":"UPLOAD"}'
    $r = Chamar POST "$Base/conjuntos" $corpo
    Write-Host "  conjunto de imoveis criado: HTTP $($r.status)"
    if ($r.status -ne '201' -and $r.status -ne '200') { Write-Host "  $($r.texto)"; return }
    $alvoImovel = $r.corpo
}
if (-not $alvoImovel.id) { Write-Host '  sem conjunto de imoveis -- paro aqui'; return }
Write-Host "  conjunto: id=$($alvoImovel.id) $($alvoImovel.nome)"

$status = (& curl.exe -s -o $resp -w '%{http_code}' -X POST `
    "$Base/conjuntos/$($alvoImovel.id)/arquivos" -H "Authorization: Bearer $env:TOKEN" `
    -F "competencia=$comp" -F "arquivos=@$PacoteCar")
$envioCar = (Get-Content $resp -Raw | ConvertFrom-Json)
Write-Host "--- envio do CAR -> HTTP $status"
foreach ($x in $envioCar.arquivos) { Write-Host "    $($x.nomeArquivo): $($x.situacao)" }
if (-not $envioCar.arquivos) { Write-Host "  o envio do CAR falhou: $(Get-Content $resp -Raw)"; return }
$primeiroCar = $envioCar.arquivos[0]
$carId = if ($primeiroCar.arquivoId) { $primeiroCar.arquivoId } else { $primeiroCar.arquivoExistenteId }

Write-Host '=== inventario do pacote'
$cont = Ler "$Base/arquivos/$carId/conteudo?tamanho=50"
foreach ($i in $cont.itens) { Write-Host "    nivel $($i.nivel)  $($i.caminho)  [$($i.formato)]" }

$r = Processar $carId
$rodadaCar = $r.corpo.rodada
Write-Host "--- processar o CAR -> HTTP $($r.status)  rodada $rodadaCar"
if (-not $rodadaCar) { Write-Host "    $($r.texto)"; return }

$r = Chamar POST "$Base/rodadas/$rodadaCar/etapas/VALIDACAO/reexecutar" $null
Write-Host "--- validar o CAR -> HTTP $($r.status)"
foreach ($e in $r.corpo.etapas) {
    if ($e.nome -eq 'VALIDACAO') {
        Write-Host "    etapa VALIDACAO t$($e.tentativa): $($e.situacao)"
        Write-Host "       $($e.mensagem)"
        foreach ($c in $e.resultado.camadas) {
            Write-Host "       camada $($c.camada) [$($c.formato)] geometria=$($c.geometria) srs=$($c.srs) registros=$($c.registros)"
            Write-Host "         campos: $($c.campos -join ', ')"
        }
    }
}

$q3 = Ler "$Base/rodadas/$rodadaCar/quarentena?tamanho=30"
Write-Host "=== quarentena do CAR: totalItens $($q3.totalItens)"
foreach ($linha in $q3.itens) {
    Write-Host "    [$($linha.camada)] linha $($linha.linha) [$($linha.regra)] campo=$($linha.campo)"
    Write-Host "       $($linha.motivo)"
}