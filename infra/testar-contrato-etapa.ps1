# Prova do contrato de etapa (M2.2, decisao D5 do marco zero) e da US#03.3.
#
# A unica prova que vale para a D5 e esta: rodar uma etapa, MATAR a
# aplicacao, subir de novo e continuar a rodada sabendo so o
# identificador dela. Se existir estado em memoria entre etapas, a
# fase 2 falha.
#
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-contrato-etapa.ps1 -Fase 1
#   (mate a aplicacao e suba de novo)
#   ..\infra\renovar-token.ps1
#   ..\infra\testar-contrato-etapa.ps1 -Fase 2

param(
    [Parameter(Mandatory = $true)][ValidateSet('1', '2')][string]$Fase,
    [string]$Base = 'http://localhost:8080/api/v1'
)

if (-not $env:TOKEN) {
    Write-Host 'SEM $env:TOKEN -- rode ..\infra\renovar-token.ps1 primeiro'
    return
}

[Console]::OutputEncoding = [Text.Encoding]::UTF8

$guardado = Join-Path $env:TEMP 'georural-rodada.txt'
$corpo = Join-Path $env:TEMP 'georural-rodada-resposta.json'

function Chamar($rotulo, $metodo, $url) {
    $status = (& curl.exe -s -o $corpo -w '%{http_code}' -X $metodo $url `
                 -H "Authorization: Bearer $env:TOKEN")
    $texto = Get-Content $corpo -Raw -EA SilentlyContinue
    Write-Host "--- $rotulo  ->  HTTP $status"

    try { $j = $texto | ConvertFrom-Json } catch { $j = $null }

    if ($j -and $j.rodada) {
        Write-Host "    rodada $($j.rodada)   aberta=$($j.aberta)   conjunto=$($j.conjuntoNome)   arquivo=$($j.arquivoNome) ($($j.competencia))"
        foreach ($e in $j.etapas) {
            Write-Host "    etapa $($e.nome) tentativa $($e.tentativa): $($e.situacao)"
            if ($e.resultado) {
                Write-Host "       resultado: arquivoId=$($e.resultado.arquivoId) zona=$($e.resultado.zona) hash=$($e.resultado.hash)"
                Write-Host "       chave: $($e.resultado.chaveObjeto)"
            }
        }
    } elseif ($j -and $j.mensagem) {
        Write-Host "    $($j.mensagem)"
    } else {
        Write-Host "    $texto"
    }
    return $j
}

if ($Fase -eq '1') {
    Write-Host '=== procurando dois arquivos no mesmo conjunto'

    # Diagnostico separado de cada causa. Antes isto dizia "nenhum
    # conjunto ATIVO" para qualquer coisa -- inclusive para a aplicacao
    # estar fora do ar -- e mandava procurar o problema no lugar errado.
    $status = (& curl.exe -s -o $corpo -w '%{http_code}' "$Base/conjuntos" `
                 -H "Authorization: Bearer $env:TOKEN")
    if ($status -eq '000') {
        Write-Host '  a API nao respondeu. A aplicacao esta no ar? (mvn spring-boot:run)'
        return
    }
    if ($status -ne '200') {
        Write-Host "  GET /conjuntos devolveu HTTP $status :"
        Write-Host "  $(Get-Content $corpo -Raw -EA SilentlyContinue)"
        if ($status -eq '401') { Write-Host '  token invalido ou expirado -- rode ..\infra\renovar-token.ps1' }
        return
    }

    $resposta = (Get-Content $corpo -Raw | ConvertFrom-Json)
    if ($null -eq $resposta.itens) {
        Write-Host '  /conjuntos respondeu sem o envelope da D2 (sem campo itens). Conversao da M2.3 nao pegou.'
        return
    }

    $conjuntos = @($resposta.itens)
    Write-Host "  $($conjuntos.Count) conjunto(s) no catalogo"
    foreach ($c in $conjuntos) { Write-Host "    id=$($c.id)  $($c.nome)  situacao=$($c.situacao)" }

    $alvo = ($conjuntos | Where-Object { $_.situacao -eq 'ATIVO' } | Select-Object -First 1)
    if (-not $alvo) {
        if ($conjuntos.Count -eq 0) { Write-Host '  o catalogo esta vazio -- cadastre um conjunto antes' }
        else { Write-Host '  existem conjuntos, mas nenhum ATIVO -- reative um antes' }
        return
    }

    $acervo = @((& curl.exe -s "$Base/conjuntos/$($alvo.id)/arquivos" -H "Authorization: Bearer $env:TOKEN" | ConvertFrom-Json).itens)
    if ($acervo.Count -lt 1) { Write-Host 'ACERVO VAZIO -- rode ..\infra\testar-us02.ps1 primeiro'; return }

    $primeiro = $acervo[0]
    $segundo = if ($acervo.Count -ge 2) { $acervo[1] } else { $null }
    Write-Host "  conjunto $($alvo.id) ($($alvo.nome))"
    Write-Host "  arquivo A = $($primeiro.id) ($($primeiro.nomeOriginal), $($primeiro.competencia))"
    if ($segundo) { Write-Host "  arquivo B = $($segundo.id) ($($segundo.nomeOriginal), $($segundo.competencia))" }

    $r = Chamar '1 abrir a rodada do arquivo A' POST "$Base/arquivos/$($primeiro.id)/processar"
    if (-not $r.rodada) { Write-Host 'nao abriu a rodada -- paro aqui'; return }

    Chamar '2 pedir de novo (tem que ser idempotente: ainda tentativa 1)' POST "$Base/arquivos/$($primeiro.id)/processar" | Out-Null

    if ($segundo) {
        Chamar '3 abrir rodada do arquivo B com a de A aberta (espera 409)' POST "$Base/arquivos/$($segundo.id)/processar" | Out-Null
    } else {
        Write-Host '--- 3 trava do conjunto: pulado (so existe um arquivo no acervo)'
    }

    @("$($r.rodada)", "$($primeiro.id)", "$(if ($segundo) { $segundo.id } else { '' })") |
        Set-Content -Path $guardado -Encoding UTF8

    Write-Host ''
    Write-Host "=== FASE 1 PRONTA. rodada aberta: $($r.rodada)"
    Write-Host '=== Agora MATE a aplicacao, suba de novo, renove o token e rode:'
    Write-Host '===   ..\infra\testar-contrato-etapa.ps1 -Fase 2'
    return
}

# ---------------- fase 2: so o identificador da rodada ----------------

if (-not (Test-Path $guardado)) {
    Write-Host 'NAO achei o arquivo da fase 1 -- rode -Fase 1 antes'
    return
}
$linhas = Get-Content $guardado
$rodada = $linhas[0].Trim()
$arquivoA = $linhas[1].Trim()
$arquivoB = if ($linhas.Count -ge 3) { $linhas[2].Trim() } else { '' }

Write-Host "=== continuando a rodada $rodada apos o reinicio, sem nenhum outro dado"

Chamar '4 ler o estado da rodada so pelo identificador' GET "$Base/rodadas/$rodada" | Out-Null
Chamar '5 reexecutar INGESTAO (espera tentativa 2)' POST "$Base/rodadas/$rodada/etapas/INGESTAO/reexecutar" | Out-Null
Chamar '6 reexecutar VALIDACAO (espera 409 explicando)' POST "$Base/rodadas/$rodada/etapas/VALIDACAO/reexecutar" | Out-Null
Chamar '7 reexecutar etapa inexistente (espera 409 listando as etapas)' POST "$Base/rodadas/$rodada/etapas/CALCULAR_TUDO/reexecutar" | Out-Null
Chamar '8 rodada inexistente (espera 404)' GET "$Base/rodadas/georural-c999-a999" | Out-Null
Chamar '9 encerrar a rodada (espera aberta=False)' POST "$Base/rodadas/$rodada/encerrar" | Out-Null

if ($arquivoB) {
    Chamar '10 abrir a rodada do arquivo B agora (a trava tem que ter liberado)' POST "$Base/arquivos/$arquivoB/processar" | Out-Null
    Write-Host '--- 11 devolvendo o conjunto ao estado anterior'
    $outra = ((Get-Content $corpo -Raw | ConvertFrom-Json).rodada)
    if ($outra) { Chamar "11 encerrar $outra" POST "$Base/rodadas/$outra/encerrar" | Out-Null }
} else {
    Write-Host '--- 10 liberacao da trava: pulado (so existe um arquivo no acervo)'
}

Chamar '12 reexecutar com a rodada encerrada (espera 409 pedindo reabrir)' POST "$Base/rodadas/$rodada/etapas/INGESTAO/reexecutar" | Out-Null
