import api from './api'

// US#29 - coleta por API, e US#34 - processamento em lote.
//   POST /api/v1/conjuntos/testar-api        -> testa antes de coletar
//   POST /api/v1/conjuntos/{id}/coletar      -> busca e guarda na bruta
//   GET  /api/v1/lotes/pendentes             -> o que ainda nao foi tratado
//   POST /api/v1/lotes/processar             -> dispara varios de uma vez

export function mensagemErroColeta(erro) {
  const status = erro?.response?.status

  if (status === 401) return 'Sua sessão expirou. Entre novamente.'
  if (status === 403) return 'Seu perfil não tem permissão para esta operação.'
  if (status === 409) return erro?.response?.data?.mensagem || 'O conjunto já tem uma rodada aberta.'
  if (erro?.code === 'ECONNABORTED') return 'A operação demorou demais. Confira o resultado antes de repetir.'
  if (erro?.isAxiosError && !erro.response) return 'Não foi possível acessar o backend.'

  return erro?.response?.data?.mensagem || erro?.response?.data?.message || erro?.message ||
    'Não foi possível concluir a operação.'
}

export const coletaService = {
  async conjuntos({ signal } = {}) {
    const { data } = await api.get('/api/v1/conjuntos', { signal, params: { tamanho: 200 } })
    const itens = Array.isArray(data?.itens) ? data.itens : data

    if (!Array.isArray(itens)) throw new Error('O backend retornou uma lista de conjuntos inválida.')

    // So faz sentido coletar de quem declara entrada por API.
    return itens.filter((c) => c.situacao === 'ATIVO' && ['API', 'AMBOS'].includes(c.formaEntrada))
  },

  async testar(conjunto) {
    const { data } = await api.post('/api/v1/conjuntos/testar-api', {
      endpoint: conjunto.apiEndpoint,
      formato: conjunto.apiFormato,
    }, { timeout: 60000 })

    return data
  },

  async coletar(conjuntoId, processar, competencia) {
    const { data } = await api.post(
      `/api/v1/conjuntos/${conjuntoId}/coletar`,
      null,
      { params: { processar: Boolean(processar), competencia: competencia || undefined }, timeout: 1800000 },
    )

    return data
  },

  async pendentes({ conjunto = '', signal } = {}) {
    const { data } = await api.get('/api/v1/lotes/pendentes', {
      signal,
      params: { conjunto: conjunto || undefined, limite: 200 },
    })

    return Array.isArray(data) ? data : []
  },

  async processarLote(arquivoIds, encerrar = true) {
    const ids = [...new Set(arquivoIds.map(Number))].filter(Number.isSafeInteger)

    if (!ids.length) throw new Error('Selecione pelo menos um arquivo.')
    if (ids.length > 200) throw new Error('O lote aceita no máximo 200 arquivos por vez.')

    const { data } = await api.post(
      '/api/v1/lotes/processar',
      { arquivoIds: ids, encerrar },
      { timeout: 1800000 },
    )

    return data
  },
}