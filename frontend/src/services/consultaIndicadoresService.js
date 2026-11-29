import api from './api'

// US#18 - consulta de indicadores, no contrato /api/v1.
//
// Parametros reais do ConsultaIndicadorController, que NAO sao os
// antigos: "versao" (nao versaoId), "imovel" (nao codigoCar), e a
// pagina e zero-based.
//
// A rosca de composicao por situacao saiu: o IndicadorLinhaResponse nao
// traz situacao por imovel -- o unico campo de situacao e o da VERSAO.
// Em vez de inventar um numero, a tela passa a mostrar a distribuicao em
// faixas, que a API devolve de verdade em /series.

export function consultaIndicadoresCancelada(erro) {
  return erro?.code === 'ERR_CANCELED' || erro?.name === 'AbortError'
}

export function mensagemErroConsultaIndicadores(erro) {
  const status = erro?.response?.status
  if (status === 401) return 'Entre com uma conta autorizada para consultar os indicadores.'
  if (status === 403) return 'Seu perfil não possui permissão para esta consulta.'
  if (erro?.code === 'ECONNABORTED' || status === 504)
    return 'A consulta demorou demais. Tente novamente.'
  if (erro?.isAxiosError && !erro.response)
    return 'Não foi possível acessar o backend. Verifique a conexão.'
  if (status === 404) return 'O indicador ou o serviço de consulta não foi encontrado.'
  if (status >= 500) return 'O servidor não conseguiu consultar os indicadores.'
  return (
    erro?.response?.data?.mensagem ||
    erro?.response?.data?.message ||
    erro?.message ||
    'Não foi possível realizar a consulta.'
  )
}

function numero(valor) {
  if (valor == null || valor === '') return null
  const n = Number(valor)
  if (!Number.isFinite(n)) throw new Error('O backend retornou um valor numérico inválido.')
  return n
}

export function formatarValorConsulta(valor, unidade = '') {
  const n = numero(valor)
  return n == null
    ? 'Não informado'
    : n.toLocaleString('pt-BR', { maximumFractionDigits: 3 }) +
        (unidade === '%' ? '%' : unidade ? ` ${unidade}` : '')
}

// Agora e a situacao da VERSAO (VIGENTE, ANTERIOR, RASCUNHO), nao a do
// indicador no imovel. Vigente e o estado bom; rascunho avisa que o
// numero ainda pode mudar.
export function apresentarSituacaoConsulta(situacao) {
  const codigo = String(situacao ?? '').toUpperCase()
  return {
    texto: codigo ? codigo.replace(/_/g, ' ') : 'Não informada',
    classe: codigo === 'VIGENTE' ? 'sucesso'
      : codigo === 'RASCUNHO' ? 'aviso'
        : 'neutro',
  }
}

export function normalizarResultadoConsulta(dado) {
  if (!dado || typeof dado.imovel !== 'string' || !dado.imovel.trim())
    throw new Error('Resultado de indicador inválido.')

  const pct = numero(dado.valorPct)
  const ha = numero(dado.valorHa)
  const valor = pct ?? ha
  const unidade = pct != null ? '%' : 'ha'

  return {
    ...dado,
    // Chave composta: a API nao devolve id de linha, e versao+imovel e
    // unico por natureza -- e a identidade do resultado.
    id: `${dado.versaoId}-${dado.imovel}`,
    car: dado.imovel,
    nome: null,
    rotulo: `CAR ${dado.imovel}`,
    versao: dado.versaoId,
    municipio: dado.municipio || 'Não informado',
    competencia: dado.competencia,
    valor,
    valorTexto: formatarValorConsulta(valor, unidade),
    pctTexto: formatarValorConsulta(pct, '%'),
    hectaresTexto: formatarValorConsulta(ha, 'ha'),
    areaBaseTexto: formatarValorConsulta(dado.areaBaseHa, 'ha'),
    ocorrencias: dado.ocorrencias ?? 0,
    situacaoApresentada: apresentarSituacaoConsulta(dado.situacaoDaVersao),
    mapa: { name: 'MapaIndicadores', query: { indicador: dado.indicador, versaoId: dado.versaoId } },
  }
}

export function prepararFiltrosConsulta({ indicador, versao = '', municipio = '', busca = '', competencia = '' }) {
  const sigla = String(indicador ?? '').trim().toUpperCase()
  if (sigla && !/^[A-Z0-9_]+$/.test(sigla)) throw new Error('Selecione um indicador válido.')

  return {
    indicador: sigla || undefined,
    versao: versao || undefined,
    municipio: String(municipio ?? '').trim() || undefined,
    imovel: String(busca ?? '').trim() || undefined,
    competencia: String(competencia ?? '').trim() || undefined,
  }
}

export function prepararOpcoesVersoes(versoes, sigla) {
  return (versoes ?? [])
    .filter((v) => !sigla || v.indicador?.toUpperCase() === String(sigla).toUpperCase())
    .map((v) => ({
      id: v.id,
      rotulo: `#${v.id} · ${v.competencia} · ${v.situacao} · ${v.registros} registro(s)`,
    }))
}

// Monta o histograma a partir das faixas que a API devolve. A
// composicao fica vazia de proposito -- ver o comentario do topo.
export function normalizarSeriesConsulta(data) {
  if (!data || !Array.isArray(data.faixas)) {
    throw new Error('O backend retornou séries de indicadores inválidas.')
  }

  const resumo = data.resumo ?? {}

  return {
    ...data,
    composicao: [],
    faixas: data.faixas.map((f) => f.rotulo),
    valores: data.faixas.map((f) => Number(f.imoveis ?? 0)),
    detalheFaixas: data.faixas.map((f) => ({
      ordem: f.ordem,
      rotulo: f.rotulo,
      de: numero(f.de),
      ate: numero(f.ate),
      imoveis: Number(f.imoveis ?? 0),
    })),
    imoveis: Number(resumo.imoveis ?? 0),
    resultados: Number(resumo.imoveis ?? 0),
    minimo: numero(resumo.minimo),
    maximo: numero(resumo.maximo),
    media: numero(resumo.media),
    somaHectares: numero(resumo.somaHectares),
    avisos: [],
    titulo: `Distribuição · ${data.indicador}`,
  }
}

export function criarConsultaIndicadoresService(cliente = api) {
  // /filtros devolve as quatro listas de apoio de uma vez. Guardar a
  // resposta evita tres chamadas iguais ao abrir a tela.
  async function filtros({ signal } = {}) {
    const { data } = await cliente.get('/api/v1/indicadores/filtros', { signal })
    return data ?? { indicadores: [], competencias: [], municipios: [], versoes: [] }
  }

  return {
    filtros,

    async catalogo({ signal } = {}) {
      const dados = await filtros({ signal })
      return (dados.indicadores ?? []).map((sigla) => ({
        sigla: String(sigla).toUpperCase(),
        nome: sigla,
        rotulo: sigla,
      }))
    },

    async versoes({ signal } = {}) {
      const dados = await filtros({ signal })
      return dados.versoes ?? []
    },

    async municipios({ signal } = {}) {
      const dados = await filtros({ signal })
      return dados.municipios ?? []
    },

    async competencias({ signal } = {}) {
      const dados = await filtros({ signal })
      return dados.competencias ?? []
    },

    async resultados(filtrosTela, pagina = 1, { signal } = {}) {
      if (!Number.isSafeInteger(pagina) || pagina < 1) throw new Error('Página inválida.')

      const { data } = await cliente.get('/api/v1/indicadores/resultados', {
        signal,
        params: {
          ...prepararFiltrosConsulta(filtrosTela),
          pagina: pagina - 1,
          tamanho: 20,
        },
      })

      if (!data || !Array.isArray(data.itens)) {
        throw new Error('Página de resultados inválida.')
      }

      return {
        itens: data.itens.map(normalizarResultadoConsulta),
        total: data.totalItens ?? data.itens.length,
        totalPaginas: data.totalPaginas ?? 1,
      }
    },

    async series(filtrosTela, { signal } = {}) {
      const { data } = await cliente.get('/api/v1/indicadores/series', {
        signal,
        params: { ...prepararFiltrosConsulta(filtrosTela), faixas: 10 },
      })
      return normalizarSeriesConsulta(data)
    },
  }
}

export const consultaIndicadoresService = criarConsultaIndicadoresService()