import api from './api'

const ROTAS = {
  versoes: '/api/v1/versoes',
  qualidade: (versaoId) => `/api/v1/versoes/${versaoId}/qualidade`,
  resultados: (versaoId) => `/api/v1/versoes/${versaoId}/resultados`,
}

export function requisicaoIndicadoresCancelada(erro) {
  return (
    erro?.code === 'ERR_CANCELED' || erro?.name === 'CanceledError' || erro?.name === 'AbortError'
  )
}

function validarLista(dados) {
  if (!Array.isArray(dados)) {
    throw new Error('O backend retornou uma lista de indicadores inválida.')
  }
  return dados
}

export function mensagemErroIndicadores(erro) {
  if (requisicaoIndicadoresCancelada(erro)) return ''

  const status = erro?.response?.status
  if (status === 404) return 'O serviço de indicadores publicados não foi encontrado.'
  if (status === 401 || status === 403) {
    return 'Você não tem permissão para consultar os indicadores publicados.'
  }
  if (erro?.isAxiosError && !erro.response) {
    return 'Não foi possível acessar o backend. Verifique a conexão e tente novamente.'
  }
  if (typeof status === 'number' && status >= 500) {
    return 'O servidor não conseguiu consultar os indicadores. Tente novamente mais tarde.'
  }

  const mensagemServidor =
    typeof erro?.response?.data?.mensagem === 'string'
      ? erro.response.data.mensagem.trim()
      : typeof erro?.response?.data?.message === 'string'
        ? erro.response.data.message.trim()
        : ''

  if (mensagemServidor) return mensagemServidor
  if (typeof erro?.message === 'string' && erro.message.trim()) return erro.message.trim()

  return 'Não foi possível consultar os indicadores publicados.'
}

async function obter(rota, params, signal) {
  const { data } = await api.get(rota, { params, signal, timeout: 30000 })
  return data
}

async function executar(operacao) {
  try {
    return await operacao()
  } catch (erro) {
    if (requisicaoIndicadoresCancelada(erro)) throw erro
    throw new Error(mensagemErroIndicadores(erro), { cause: erro })
  }
}

// A conferencia agora le duas rotas por versao:
//   GET /api/v1/versoes/{id}/qualidade   -> o veredito e as regras
//   GET /api/v1/versoes/{id}/resultados  -> as linhas calculadas
//
// "Indicadores publicados com conformes/nao conformes" nao existe mais:
// aquilo era conformidade por imovel, que a API nova nao devolve.
//
// A leitura e tolerante de proposito -- o QualidadeResponse nao foi
// conferido contra a API no ar, e campo faltando nao pode derrubar a
// tela inteira com "relatorio invalido".
function numeroOuZero(valor) {
  const n = Number(valor)
  return Number.isFinite(n) ? n : 0
}

function calcularDetalheVersao(versaoItem, qualidade, resultados) {
  const q = qualidade ?? {}
  const regras = Array.isArray(q.regras) ? q.regras : []
  const falharam = regras.filter((r) => r?.aprovada === false)
  const temBloqueio = falharam.some((r) => r.severidade === 'BLOQUEIA')

  const recebidas = numeroOuZero(q.totalRegistros ?? versaoItem.registros)
  const entraram = numeroOuZero(q.registrosValidos)
  const quarentena = numeroOuZero(q.registrosEmQuarentena ?? q.registrosInvalidos)
  const percentual = recebidas > 0 ? Math.round((entraram / recebidas) * 100) : 100

  const conclusao = temBloqueio
    ? { classe: 'erro', texto: 'Bloqueada por regras' }
    : q.aprovado === true
      ? { classe: 'sucesso', texto: 'Pronta para publicar' }
      : { classe: 'aviso', texto: 'Atenção na conferência' }

  // Os "blocos" eram composicao por situacao do imovel, que a API nova
  // nao devolve. Lista vazia esconde a secao inteira na tela, em vez de
  // desenhar barra sem dado -- as regras ja aparecem logo abaixo.
  const blocos = []
  return {
    conclusao,
    recebidas,
    entraram,
    quarentena,
    imoveisCalculados: resultados.length > 0 ? resultados.length : null,
    percentual,
    percentualTexto: percentual.toLocaleString('pt-BR'),
    blocos,
    regrasQueFalharam: falharam.map((r) => ({
      nomeRegra: r.nomeRegra ?? r.nome ?? 'Regra',
      severidade: r.severidade ?? '',
      tipo: r.tipo ?? '',
      quantidade: numeroOuZero(r.registrosAfetados),
      registrosAfetados: numeroOuZero(r.registrosAfetados),
    })),
    motivos: Array.isArray(q.motivosReprovacao) ? q.motivosReprovacao : [],
  }
}

export const qualidadeIndicadoresService = {
  // "Lista de indicadores publicados" virou a lista de versoes: cada
  // versao e de um indicador so.
  listar(indicador, { signal } = {}) {
    return executar(async () => {
      const dados = await obter(ROTAS.versoes, undefined, signal)
      const itens = validarLista(Array.isArray(dados?.itens) ? dados.itens : dados)
      const sigla = indicador && indicador !== 'TODOS' ? String(indicador).toUpperCase() : ''
      return itens.filter((v) => !sigla || String(v.indicador ?? '').toUpperCase() === sigla)
    })
  },

  resultados(versaoId, indicador, { signal } = {}) {
    return executar(async () => {
      const dados = await obter(ROTAS.resultados(versaoId), undefined, signal)
      return validarLista(Array.isArray(dados?.itens) ? dados.itens : dados)
    })
  },

  qualidade(versaoId, { signal } = {}) {
    return executar(async () => obter(ROTAS.qualidade(versaoId), undefined, signal))
  },

  carregarDetalhe(versaoItem, { signal } = {}) {
    return executar(async () => {
      const [qualidade, resultados] = await Promise.all([
        this.qualidade(versaoItem.id, { signal }).catch(() => null),
        this.resultados(versaoItem.id, 'TODOS', { signal }).catch(() => []),
      ])

      return calcularDetalheVersao(versaoItem, qualidade, resultados)
    })
  },
}

export default qualidadeIndicadoresService