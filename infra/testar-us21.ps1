# Prova da US#21: indicadores consolidados nos 399 municipios do Parana.
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-us21.ps1
#
# A conferencia que vale: o codigo do CAR embute o codigo do IBGE --
# PR-4106456-... e Coronel Domingos Soares, PR-4118204-... e Paranagua.
# O script NAO tem esses numeros escritos. Ele extrai o codigo do recibo
# do imovel e compara com o municipio que a ATRIBUICAO ESPACIAL achou.
# Geometria conferida contra o que o orgao escreveu, sem eu dizer a
# resposta para o sistema.
#
# NAO E IDEMPOTENTE no sentido de nao sujar: a carga e a atribuicao sao
# (MERGE e delete-antes-de-inserir), mas rodar nao desfaz nada.

param(
    [string]$Base = 'http://localhost:8080/api/v1',
    [string]$RodadaMalha = 'georural-c22-a23',
    [string]$CamadaMalha = 'PR_Municipios_2025'
)

if (-not $env:TOKEN) { Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1'; return }

$ping = (& curl.exe -s --max-time 30 -o NUL -w '%{http_code}' "$Base/tipos-conjunto" -H "Authorization: Bearer $env:TOKEN")
if ($ping -ne '200') { Write-Host "API nao respondeu (HTTP $ping). Suba a aplicacao antes."; return }
Write-Host 'API no ar.'

$dir = Join-Path $env:TEMP 'georural-us21'
Remove-Item $dir -Recurse -Force -EA SilentlyContinue
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$resp = Join-Path $dir 'r.json'

function Chamar($metodo, $url, $corpo) {
    $a = @('-s','--max-time','300','-o',$resp,'-w','%{http_code}','-X',$metodo,$url,'-H',"Authorization: Bearer $env:TOKEN")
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

# O codigo do IBGE sai do recibo do CAR: PR-4106456-<hash>.
function CodigoDoRecibo($identificador) {
    $p = "$identificador".Split('-')
    if ($p.Count -ge 2 -and $p[1] -match '^[0-9]{7}$') { return $p[1] }
    return $null
}

# ------------------------------------------------- carga da malha
Write-Host ''
Write-Host '--- carga da malha do IBGE ---'
$r = Chamar POST "$Base/municipios/carregar?rodada=$RodadaMalha&camada=$CamadaMalha" $null
Anotar 'US#21 carga responde 200' ($r.status -eq '200') "HTTP $($r.status)"
if ($r.status -ne '200') { Write-Host "  PAREI: $($r.texto)"; return }
Anotar 'US#21 carregou os 399 municipios' ($r.corpo.municipios -eq 399) $r.corpo.municipios
Write-Host ("  {0} municipio(s)" -f $r.corpo.municipios)

# idempotencia: a segunda carga tem que dar o mesmo numero, nao 798
$r2 = Chamar POST "$Base/municipios/carregar?rodada=$RodadaMalha&camada=$CamadaMalha" $null
Anotar 'US#21 carga e idempotente' ($r2.corpo.municipios -eq 399) $r2.corpo.municipios

# ------------------------------------------------- atribuicao
Write-Host ''
Write-Host '--- atribuicao imovel -> municipio ---'
$versoes = @((Ler "$Base/versoes").itens)
$icvs = @($versoes | Where-Object { $_.indicador -eq 'ICV' } | Select-Object -First 2)
if ($icvs.Count -eq 0) { Write-Host '  PAREI: nao ha versao de ICV.'; return }

# Cada versao de ICV traz, na linhagem, a rodada do imovel. Atribui cada
# uma -- assim o script nao precisa saber quais rodadas existem.
$rodadas = @()
foreach ($v in $icvs) {
    $lin = Ler "$Base/versoes/$($v.id)/linhagem"
    $im = ($lin.insumos | Where-Object { $_.papel -eq 'IMOVEL' } | Select-Object -First 1)
    if ($im -and ($rodadas -notcontains $im.execucao.rodada)) { $rodadas += $im.execucao.rodada }
}
foreach ($rod in $rodadas) {
    $a = Chamar POST "$Base/rodadas/$rod/municipios/atribuir?camada=Area_do_Imovel" $null
    Write-Host ("  {0}: HTTP {1}, {2} atribuicao(oes)" -f $rod, $a.status, $a.corpo.atribuicoes)
    Anotar "US#21 atribuiu a rodada $rod" ($a.status -eq '200' -and $a.corpo.atribuicoes -ge 1) `
        "$($a.corpo.atribuicoes)"
}

# ------------------------------- a conferencia independente
Write-Host ''
Write-Host '--- geometria contra o codigo escrito no recibo do CAR ---'
foreach ($v in $icvs) {
    $res = @((Ler "$Base/versoes/$($v.id)/resultados").itens)
    if ($res.Count -eq 0) { continue }
    $esperado = CodigoDoRecibo $res[0].identificador
    if (-not $esperado) { continue }

    $cons = Ler "$Base/indicadores/ICV/municipios?versao=$($v.id)&incluirSemDados=false"
    $achados = @($cons.municipios | Where-Object { $_.imoveis -gt 0 })
    $obtido = if ($achados.Count -ge 1) { $achados[0].codigoIbge } else { '(nenhum)' }

    Write-Host ("  versao {0}: recibo diz {1}, geometria achou {2} ({3})" -f `
        $v.id, $esperado, $obtido, $(if ($achados.Count -ge 1) { $achados[0].nome } else { '-' }))
    Anotar "US#21 versao $($v.id): geometria bate com o recibo" ($obtido -eq $esperado) `
        "$esperado vs $obtido"
    Anotar "US#21 versao $($v.id): um municipio com dado" ($achados.Count -eq 1) $achados.Count
}

# ------------------------------------------------- consolidado
Write-Host ''
Write-Host '--- consolidado, sentido e faixas ---'
$alvo = $icvs[0].id
$c = Ler "$Base/indicadores/ICV/municipios?versao=$alvo&faixas=5"

Anotar 'US#21 traz os 399 municipios'   ($c.resumo.total -eq 399) $c.resumo.total
Anotar 'US#21 ICV e MAIOR_MELHOR'       ($c.sentido -eq 'MAIOR_MELHOR') $c.sentido
Anotar 'US#21 ICV tem escala fixa'      ($c.escala -eq 'FIXA') $c.escala
Anotar 'US#21 cinco faixas'             (@($c.faixas).Count -eq 5) @($c.faixas).Count

# Em MAIOR_MELHOR a faixa mais BAIXA e a pior: ordem 1 -> qualidade 1.
$f1 = ($c.faixas | Where-Object { $_.ordem -eq 1 })
$f5 = ($c.faixas | Where-Object { $_.ordem -eq 5 })
Anotar 'US#21 MAIOR_MELHOR: faixa baixa e a pior' `
    ($f1.faixaNaQualidade -eq 1 -and $f5.faixaNaQualidade -eq 5) `
    "ordem1=$($f1.faixaNaQualidade) ordem5=$($f5.faixaNaQualidade)"

$somaFaixas = 0
foreach ($f in @($c.faixas)) { $somaFaixas += $f.municipios }
Anotar 'US#21 faixas somam os municipios com dado' ($somaFaixas -eq $c.resumo.comDados) `
    "$somaFaixas de $($c.resumo.comDados)"

$sem = @($c.municipios | Where-Object { $_.imoveis -eq 0 } | Select-Object -First 1)
Anotar 'US#21 municipio sem dado nao tem ranking nem faixa' `
    ($sem.Count -eq 1 -and $null -eq $sem[0].ranking -and $null -eq $sem[0].faixa) `
    "ranking=$($sem[0].ranking) faixa=$($sem[0].faixa)"

$semLista = Ler "$Base/indicadores/ICV/municipios?versao=$alvo&incluirSemDados=false"
Anotar 'US#21 incluirSemDados=false corta os sem dado' `
    (@($semLista.municipios).Count -eq $semLista.resumo.comDados) `
    "$(@($semLista.municipios).Count) linha(s)"

# ----------------------- a inversao do sentido, que e o ponto da US
$isap = ($versoes | Where-Object { $_.indicador -eq 'ISAP' } | Select-Object -First 1)
if ($isap) {
    $ci = Ler "$Base/indicadores/ISAP/municipios?versao=$($isap.id)&faixas=5"
    $i1 = ($ci.faixas | Where-Object { $_.ordem -eq 1 })
    $i5 = ($ci.faixas | Where-Object { $_.ordem -eq 5 })
    Anotar 'US#21 ISAP e MENOR_MELHOR' ($ci.sentido -eq 'MENOR_MELHOR') $ci.sentido
    Anotar 'US#21 MENOR_MELHOR: faixa ALTA e a pior (inverteu)' `
        ($i1.faixaNaQualidade -eq 5 -and $i5.faixaNaQualidade -eq 1) `
        "ordem1=$($i1.faixaNaQualidade) ordem5=$($i5.faixaNaQualidade)"
}

$ifc = ($versoes | Where-Object { $_.indicador -eq 'IFC' } | Select-Object -First 1)
if ($ifc) {
    $cf = Ler "$Base/indicadores/IFC/municipios?versao=$($ifc.id)"
    Anotar 'US#21 IFC sem escala fixa: faixas saem dos dados' ($cf.escala -eq 'DOS_DADOS') $cf.escala
    Anotar 'US#21 IFC e densidade, nao percentual' ($cf.unidade -like '*focos*') $cf.unidade
}

# ------------------------------------------------- recusas
Write-Host ''
Write-Host '--- recusas ---'
$r = Chamar GET "$Base/indicadores/XPTO/municipios" $null
Anotar 'US#21 recusa indicador que nao existe' ($r.status -eq '404') "HTTP $($r.status)"

$outro = ($versoes | Where-Object { $_.indicador -ne 'ICV' } | Select-Object -First 1)
if ($outro) {
    $r = Chamar GET "$Base/indicadores/ICV/municipios?versao=$($outro.id)" $null
    Anotar 'US#21 recusa versao de outro indicador' ($r.status -eq '409') "HTTP $($r.status)"
}

$r = Chamar POST "$Base/rodadas/georural-nao-existe/municipios/atribuir" $null
Anotar 'US#21 recusa rodada inexistente' ($r.status -eq '404') "HTTP $($r.status)"

# ------------------------------------------------- fim
Write-Host ''
Write-Host '=========================================================='
$falhou = 0
foreach ($i in $itens) {
    $marca = if ($i.ok) { 'ok    ' } else { 'FALHOU' }
    if (-not $i.ok) { $falhou++ }
    Write-Host ("  {0}  {1,-50} {2}" -f $marca, $i.nome, $i.valor)
}
Write-Host '=========================================================='
if ($falhou -eq 0) {
    Write-Host ("US#21 fechou: {0} itens ok." -f $itens.Count)
} else {
    Write-Host ("$falhou de $($itens.Count) FALHARAM.")
}