import api from './api'

export const rotulosComparacao = {
  IGUAL: 'Igual',
  ALTEROU: 'Alterado',
  ENTROU: 'Apenas em B',
  SAIU: 'Apenas em A',
  AMBIGUO: 'Ambíguo',
  SO_EM_A: 'Apenas em A',
  SO_EM_B: 'Apenas em B',
  COMPETENCIA: 'Competência',
  SEM_EXPLICACAO_NA_LINHAGEM: 'Sem explicação na linhagem',
  NADA_MUDOU: 'Nada mudou',
  ALTERADO: 'Alterado',
  APENAS_EM_A: 'Apenas em A',
  APENAS_EM_B: 'Apenas em B',
  REGRA: 'Regra',
  PARAMETRO: 'Parâmetro',
  DADO_DE_ORIGEM: 'Dado de origem',
  NAO_IDENTIFICADO: 'Não identificado',
}

export function formatarValorComparacao(valor, unidade = '') {
  return valor == null
    ? 'Não informado'
    : Number(valor).toLocaleString('pt-BR', { maximumFractionDigits: 3 }) +
        (unidade ? ` ${unidade}` : '')
}

export function mensagemErroComparacao(erro) {
  if (erro?.response?.status === 401)
    return 'Sua sessão expirou. Entre novamente para consultar a comparação.'
  if (erro?.response?.status === 403) return 'Seu perfil não tem permissão para comparar versões.'
  return (
    erro?.response?.data?.mensagem ||
    erro?.response?.data?.message ||
    erro?.message ||
    'Não foi possível carregar a comparação.'
  )
}

export function criarComparacaoVersoesService(cliente = api) {
  return {
    async listarVersoes({ signal } = {}) {
      const { data } = await cliente.get('/api/v1/versoes', { signal })
      const itens = Array.isArray(data?.itens) ? data.itens : data
      if (!Array.isArray(itens)) throw new Error('Lista de versões inválida.')
      return itens.filter((v) => v.publicadaEm && v.situacao === 'PUBLICADA')
    },
    async comparar(
      { indicador, versaoA, versaoB, apenasAlterados = false, pagina = 0, tamanho = 20 },
      { signal } = {},
    ) {
      if (!indicador || !/^[1-9]\d*$/.test(String(versaoA)) || !/^[1-9]\d*$/.test(String(versaoB)))
        throw new Error('Selecione o indicador e as duas versões publicadas.')
      if (String(versaoA) === String(versaoB))
        throw new Error('Escolha duas versões diferentes para comparar.')
      if (
        !Number.isInteger(pagina) ||
        pagina < 0 ||
        !Number.isInteger(tamanho) ||
        tamanho < 1 ||
        tamanho > 200
      )
        throw new Error('Paginação inválida.')
      const { data } = await cliente.get('/api/v1/versoes/comparar', {
        signal,
        params: { a: versaoA, b: versaoB },
      })
      if (!data?.resumo || !Array.isArray(data.imoveis) || !data.a || !data.b)
        throw new Error('Resposta da comparação inválida.')
      if (String(data.a.id) !== String(versaoA) || String(data.b.id) !== String(versaoB) ||
          data.a.indicador !== indicador || data.b.indicador !== indicador)
        throw new Error('A comparação retornada não corresponde à seleção.')
      const itens = data.imoveis.filter(i => !apenasAlterados || i.situacao !== 'IGUAL')
      const totalPaginas = Math.ceil(itens.length / tamanho)
      const atual = Math.min(pagina, Math.max(0, totalPaginas - 1))
      return { ...data, imoveis: { itens: itens.slice(atual * tamanho, (atual + 1) * tamanho),
        totalItens: itens.length, totalPaginas, pagina: atual, primeira: atual === 0,
        ultima: atual + 1 >= totalPaginas } }
    },
  }
}

export const comparacaoVersoesService = criarComparacaoVersoesService()
