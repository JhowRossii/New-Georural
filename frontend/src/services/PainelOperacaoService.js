import api from './api'

// US#28 - painel da operacao, no contrato /api/v1.
//
// As quatro rotas antigas (/api/pipeline/*) nao existem mais. O mapa:
//   /api/pipeline/resumo              -> /api/v1/operacao/resumo
//   /api/pipeline/execucoes           -> /api/v1/operacao/execucoes
//   /api/pipeline/execucoes/{id}/etapas -> /api/v1/rodadas/{rodada}
//   /api/pipeline/etapas/{etapa}      -> /api/v1/rodadas/{rodada}/etapas/{etapa}/reexecutar
//
// A saida de cada metodo foi mantida igual a de antes, para a tela nao
// precisar mudar junto.

function mensagemErro(erro) {
  const dados = erro?.response?.data

  const mensagem =
    typeof dados?.mensagem === 'string' ? dados.mensagem.trim()
      : typeof dados?.message === 'string' ? dados.message.trim()
        : ''

  if (mensagem) return mensagem

  if (erro?.isAxiosError && !erro.response) {
    return 'Não foi possível acessar o backend. Verifique se ele está em execução.'
  }

  if (erro?.response?.status >= 500) {
    return 'O servidor não conseguiu concluir a operação.'
  }

  return erro?.message || 'Não foi possível concluir a operação.'
}

async function requisitar(operacao) {
  try {
    return await operacao()
  } catch (erro) {
    throw new Error(mensagemErro(erro), { cause: erro })
  }
}

// A API devolve Pagina<T> em algumas rotas e lista crua em outras.
// Aceitar as duas evita quebrar quando uma delas mudar.
function itens(data) {
  if (Array.isArray(data)) return data
  if (Array.isArray(data?.itens)) return data.itens
  return []
}

// O back filtra por intervalo de datas, nao por "ultimos N dias".
function periodo(dias) {
  const n = Number(dias)
  if (!Number.isFinite(n) || n <= 0) return {}

  const ate = new Date()
  const de = new Date(ate.getTime() - (n - 1) * 86400000)
  const iso = (d) => d.toISOString().slice(0, 10)

  return { de: iso(de), ate: iso(ate) }
}

// O seletor da tela mistura duas perguntas diferentes, como voce notou:
// FALHADAS pergunta pela etapa, AGUARDANDO e REPROVADAS perguntam pela
// situacao da VERSAO gerada. O /operacao/execucoes so responde a
// primeira; as outras duas ficam sem filtro no servidor e a tela filtra
// o que recebeu, em vez de pedir algo que a API nao sabe responder.
const SITUACAO_POR_FILTRO = {
  FALHADAS: 'FALHOU',
  FALHOU: 'FALHOU',
  CONCLUIDAS: 'CONCLUIDA',
  EM_ANDAMENTO: 'EM_ANDAMENTO',
  COM_RESSALVA: 'COM_RESSALVA',
}

export const operacaoService = {
  conjuntos() {
    return requisitar(async () => itens((await api.get('/api/v1/conjuntos', {
      params: { tamanho: 200 },
    })).data))
  },

  resumo({ conjuntoId, dias }) {
    return requisitar(async () => {
      const { data } = await api.get('/api/v1/operacao/resumo', {
        params: { conjunto: conjuntoId || undefined, ...periodo(dias) },
      })
      return data
    })
  },

  execucoes({ conjuntoId, filtro, limite, dias }) {
    return requisitar(async () => {
      const { data } = await api.get('/api/v1/operacao/execucoes', {
        params: {
          conjunto: conjuntoId || undefined,
          situacao: SITUACAO_POR_FILTRO[String(filtro ?? '').toUpperCase()],
          tamanho: limite || 50,
          ...periodo(dias),
        },
      })
      return itens(data)
    })
  },

  // Recebe o nome da rodada (o antigo dagRunId: os dois sao a mesma
  // coisa, "georural-c1-a7"). Devolve a rodada inteira, que ja traz a
  // lista de etapas com tentativa, situacao e mensagem.
  etapas(rodada) {
    return requisitar(async () => {
      const { data } = await api.get(
        `/api/v1/rodadas/${encodeURIComponent(rodada)}`,
      )
      return data
    })
  },

  // conjuntoId e arquivoBrutoId nao sao mais necessarios: a rodada ja
  // sabe de que arquivo e de que conjunto ela e. Continuam na
  // assinatura para a tela nao precisar mudar a chamada.
  reprocessarEtapa({ etapa, dagRunId, rodada, forcar = false }) {
    const alvo = rodada || dagRunId
    return requisitar(async () => {
      const { data } = await api.post(
        `/api/v1/rodadas/${encodeURIComponent(alvo)}` +
        `/etapas/${encodeURIComponent(etapa)}/reexecutar`,
        null,
        { params: { forcar }, timeout: 600000 },
      )
      return data
    })
  },

  // US#10 - roda a cadeia automatica inteira de uma rodada.
  executar(rodada) {
    return requisitar(async () => {
      const { data } = await api.post(
        `/api/v1/rodadas/${encodeURIComponent(rodada)}/executar`,
        null,
        { timeout: 600000 },
      )
      return data
    })
  },

  encerrar(rodada) {
    return requisitar(async () => {
      const { data } = await api.post(
        `/api/v1/rodadas/${encodeURIComponent(rodada)}/encerrar`,
      )
      return data
    })
  },
}