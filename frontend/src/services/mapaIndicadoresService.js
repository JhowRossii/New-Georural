import api from './api'
import { normalizarGeoJson } from './mapaRenderizacaoService'
import {
  prepararCamadasIndicadores,
  obterEstiloIndicador,
} from './camadasIndicadoresService'

const numeros = new Intl.NumberFormat('pt-BR', {
  maximumFractionDigits: 2,
})

const situacoesIapp = {
  CALCULADO: 'Calculado',
  SEM_APP: 'Sem APP no imóvel',
  CAMADA_INDISPONIVEL: 'Camada indisponível',
}

const situacoesIsap = {
  COM_SOBREPOSICAO: 'Com sobreposição',
  SEM_SOBREPOSICAO: 'Sem sobreposição',
  CAMADA_INDISPONIVEL: 'Camada indisponível',
}

const situacoesIfc = {
  SEM_FOCO: 'Sem focos de calor',
  SEM_FOCOS: 'Sem focos de calor',
  COM_FOCOS: 'Com focos de calor',
  AREA_INVALIDA: 'Área do imóvel inválida',
}

const situacoesIdesmat = {
  COM_DESMATAMENTO: 'Com desmatamento',
  SEM_DESMATAMENTO: 'Sem desmatamento',
  COM_SUPRESSAO: 'Com supressão',
  SEM_SUPRESSAO: 'Sem supressão',
}

export function apresentarSituacaoIndicador(indicador) {
  const sigla = indicador.sigla?.trim().toUpperCase()
  const situacao = indicador.situacao

  if (sigla === 'IDESMAT') {
    return situacoesIdesmat[situacao] || situacao || 'Não informada'
  }

  if (sigla === 'IFC') {
    return situacoesIfc[situacao] || situacao || 'Não informada'
  }

  if (sigla === 'IAPP') {
    return situacoesIapp[situacao] || situacao || 'Não informada'
  }

  if (sigla === 'ISAP') {
    return situacoesIsap[situacao] || situacao || 'Não informada'
  }

  return situacao || 'Não informada'
}

function colecao(valor) {
  const dado = normalizarGeoJson(valor)

  return dado.type === 'FeatureCollection'
    ? dado
    : {
        type: 'FeatureCollection',
        features: [dado],
      }
}

export function normalizarImovel(dado) {
  if (
    !dado ||
    typeof dado.codigoCar !== 'string' ||
    !dado.codigoCar.trim()
  ) {
    throw new Error('A API retornou um imóvel sem código CAR.')
  }

  if (!Array.isArray(dado.indicadores)) {
    throw new Error('A API retornou uma lista de indicadores inválida.')
  }

  const siglas = new Set()

  const indicadores = dado.indicadores.map((indicador) => {
    const sigla =
      typeof indicador?.sigla === 'string'
        ? indicador.sigla.trim().toUpperCase()
        : ''

    if (!sigla || siglas.has(sigla)) {
      throw new Error(
        'A API retornou indicadores com siglas ausentes ou repetidas.',
      )
    }

    siglas.add(sigla)

    return {
      ...indicador,
      id: sigla,
      sigla,
      nome: indicador.nome || obterEstiloIndicador(sigla).nome,
      geojson: colecao(indicador.features),
      situacaoTexto: apresentarSituacaoIndicador({
        ...indicador,
        sigla,
      }),
    }
  })

  const geometria = colecao(dado.geometria)
  const codigoCar = dado.codigoCar.trim()

  return {
    id: dado.id,
    codigoCar,
    municipio: dado.municipio ?? null,
    areaTotal: dado.areaTotal ?? null,
    geojson: {
      type: 'FeatureCollection',
      features: geometria.features.map((feature) => ({
        ...feature,
        properties: {
          ...feature.properties,
          imovelId: dado.id,
          codigoCar,
          municipio: dado.municipio ?? null,
          areaTotal: dado.areaTotal ?? null,
        },
      })),
    },
    indicadores,
  }
}

export function criarVisaoGeral(imoveis) {
  return {
    type: 'FeatureCollection',
    features: imoveis.flatMap((imovel) => imovel.geojson.features),
  }
}

export function criarCamadas(imovel) {
  return prepararCamadasIndicadores(
    (imovel?.indicadores ?? []).flatMap((indicador) =>
      indicador.sigla === 'IAPP'
        ? [
            {
              ...indicador,
              nome: 'APP vegetada',
            },
            ...(indicador.geojsonPassivo ? [{
              id: 'IAPP-passivo',
              sigla: 'IAPP',
              variante: 'passivo',
              nome: 'Passivo ambiental de APP',
              geojson: indicador.geojsonPassivo,
            }] : []),
          ]
        : [indicador],
    ),
  )
}

function mensagemGeometria(indicador, camadas) {
  if (indicador.avisoGeometria) {
    return indicador.avisoGeometria
  }

  const temCamada = camadas.some((camada) =>
    indicador.sigla === 'IAPP'
      ? camada.sigla === indicador.sigla
      : camada.id === indicador.id,
  )

  if (temCamada) {
    return ''
  }

  if (indicador.sigla === 'IDESMAT') {
    return ['SEM_DESMATAMENTO', 'SEM_SUPRESSAO'].includes(
      indicador.situacao,
    )
      ? 'Sem desmatamento registrado no resultado vigente.'
      : 'Geometria do desmatamento indisponível no resultado do backend.'
  }

  if (indicador.sigla === 'IFC') {
    const semFocos =
      indicador.valorAbsoluto != null &&
      indicador.valorAbsoluto !== '' &&
      Number(indicador.valorAbsoluto) === 0

    return semFocos
      ? 'Nenhum foco registrado no período apurado.'
      : 'Localização dos focos indisponível no resultado do backend.'
  }

  if (indicador.sigla === 'IAPP') {
    return 'Geometria de APP indisponível.'
  }

  return 'Geometria da sobreposição indisponível.'
}

export function criarResumosIndicadoresMapa(imovel) {
  if (!imovel) return []

  const camadas = criarCamadas(imovel)

  return imovel.indicadores
    .filter((indicador) =>
      ['ISAP', 'IDESMAT', 'IFC', 'IAPP'].includes(indicador.sigla),
    )
    .map((indicador) => ({
      id: indicador.id,
      titulo: `${indicador.sigla} · ${indicador.nome}`,
      cor: obterEstiloIndicador(indicador.sigla).cor,
      situacao: apresentarSituacaoIndicador(indicador),
      valores: detalharResultado(indicador),
      mensagem: mensagemGeometria(indicador, camadas),
    }))
}

export function formatarNumero(valor, unidade = '') {
  if (
    valor == null ||
    valor === '' ||
    !Number.isFinite(Number(valor))
  ) {
    return 'Não informado'
  }

  return numeros.format(Number(valor)) + (unidade ? ` ${unidade}` : '')
}

export function formatarResultado(indicador) {
  const sigla = indicador.sigla?.trim().toUpperCase()

  if (sigla === 'IFC' || sigla === 'IDESMAT') {
    return (
      detalharResultado(indicador)
        .map((campo) => campo.valor)
        .join(' · ') || 'Resultado não informado'
    )
  }

  const valores = []

  if (indicador.valorPercentual != null) {
    valores.push(formatarNumero(indicador.valorPercentual, '%'))
  }

  if (indicador.valorHectares != null) {
    valores.push(formatarNumero(indicador.valorHectares, 'ha'))
  }

  if (indicador.valorAbsoluto != null) {
    // A unidade do indicador descreve o percentual,
    // não necessariamente o valor absoluto.
    const unidadeAbsoluta =
      indicador.unidade?.trim() === '%'
        ? '(valor absoluto)'
        : indicador.unidade

    valores.push(
      formatarNumero(indicador.valorAbsoluto, unidadeAbsoluta),
    )
  }

  return valores.length
    ? valores.join(' · ')
    : 'Resultado não informado'
}

export function detalharResultado(indicador) {
  const campos = []
  const sigla = indicador.sigla?.trim().toUpperCase()

  if (sigla === 'IDESMAT') {
    if (indicador.valorPercentual != null) {
      campos.push({
        legenda: 'Percentual desmatado',
        valor: formatarNumero(indicador.valorPercentual, '%'),
      })
    }

    const area = indicador.valorHectares ?? indicador.valorAbsoluto

    if (area != null) {
      campos.push({
        legenda: 'Área desmatada',
        valor: formatarNumero(area, 'ha'),
      })
    }

    return campos
  }

  if (sigla === 'IFC') {
    if (indicador.valorPercentual != null) {
      const valor = Number(indicador.valorPercentual)

      campos.push({
        legenda: 'Índice de focos de calor',
        valor:
          indicador.valorPercentual !== '' && Number.isFinite(valor)
            ? `${valor.toLocaleString('pt-BR', {
                maximumFractionDigits: 4,
              })} focos/1.000 ha`
            : 'Não informado',
      })
    }

    if (indicador.valorAbsoluto != null) {
      campos.push({
        legenda: 'Focos no período',
        valor: formatarNumero(indicador.valorAbsoluto),
      })
    }

    return campos
  }

  const app = sigla === 'IAPP'
  const coberturaVegetal = sigla === 'ICV'
  const areasProtegidas = sigla === 'ISAP'

  if (indicador.valorPercentual != null) {
    campos.push({
      legenda: 'Percentual',
      valor: formatarNumero(indicador.valorPercentual, '%'),
    })
  }

  if (indicador.valorHectares != null) {
    const deficitReserva =
      sigla === 'IRL' && Number(indicador.valorHectares) < 0

    campos.push({
      legenda: deficitReserva
        ? 'Déficit de Reserva Legal'
        : coberturaVegetal
          ? 'Área de vegetação nativa'
          : areasProtegidas
            ? 'Área sobreposta'
            : app
              ? 'APP vegetada'
              : 'Área',
      valor: formatarNumero(
        deficitReserva
          ? Math.abs(Number(indicador.valorHectares))
          : indicador.valorHectares,
        'ha',
      ),
    })
  }

  if (
    indicador.valorAbsoluto != null &&
    (!areasProtegidas || indicador.valorHectares == null)
  ) {
    const numero = Number(indicador.valorAbsoluto)

    campos.push({
      legenda: coberturaVegetal
        ? 'Saldo de vegetação nativa'
        : areasProtegidas
          ? 'Área sobreposta'
          : app
            ? 'Passivo ambiental de APP'
            : 'Valor absoluto',
      valor:
        indicador.valorAbsoluto !== '' && Number.isFinite(numero)
          ? numero.toLocaleString('pt-BR', {
              maximumFractionDigits: 3,
            }) +
            (coberturaVegetal || areasProtegidas || app ? ' ha' : '')
          : 'Não informado',
    })
  }

  return campos
}

export function requisicaoCancelada(erro) {
  return (
    erro?.code === 'ERR_CANCELED' ||
    erro?.name === 'AbortError'
  )
}

export function obterMensagemErro(erro) {
  const status = erro?.response?.status

  if (status === 404) {
    return 'O imóvel ou o endpoint solicitado não foi encontrado.'
  }

  if (status === 401 || status === 403) {
    return 'Você não tem autorização para consultar esses dados.'
  }

  if (status >= 500) {
    return (
      'O servidor não conseguiu carregar os dados do mapa. ' +
      'Tente novamente.'
    )
  }

  if (erro?.code === 'ECONNABORTED') {
    return 'O servidor demorou para responder. Tente novamente.'
  }

  if (erro?.request && !erro.response) {
    return 'Não foi possível conectar ao backend.'
  }

  const mensagem =
    erro?.response?.data?.mensagem ||
    erro?.response?.data?.message

  return typeof mensagem === 'string' && mensagem.trim()
    ? mensagem
    : erro?.message || 'Não foi possível carregar os dados do mapa.'
}

// US#05 + US#12. A API nova devolve o mapa POR VERSAO
// (GET /api/v1/mapa/{versaoId}), e cada versao e de um indicador so.
// A tela precisa dos indicadores separados E todos juntos no mesmo
// imovel, entao a juncao acontece aqui: pega as versoes vigentes, le o
// mapa de cada uma e funde por codigo CAR.
//
// E a divida 18 do estado-atual resolvida pelo caminho "juncao no
// front"; o outro caminho seria uma rota nova no backend.
function fundir(imoveis) {
  const porCar = new Map()

  for (const imovel of imoveis) {
    const atual = porCar.get(imovel.codigoCar)

    if (!atual) {
      porCar.set(imovel.codigoCar, imovel)
      continue
    }

    const siglas = new Set(atual.indicadores.map((i) => i.sigla))

    atual.indicadores = [
      ...atual.indicadores,
      ...imovel.indicadores.filter((i) => !siglas.has(i.sigla)),
    ]

    if (!atual.geojson.features.length) atual.geojson = imovel.geojson
    if (atual.municipio == null) atual.municipio = imovel.municipio
    if (atual.areaTotal == null) atual.areaTotal = imovel.areaTotal
  }

  return [...porCar.values()]
}

export function criarMapaIndicadoresService(cliente = api) {
  async function versoesVigentes(signal) {
    const { data } = await cliente.get('/api/v1/versoes', { signal })
    const itens = Array.isArray(data?.itens) ? data.itens : data

    if (!Array.isArray(itens)) {
      throw new Error('A API retornou uma lista de versões inválida.')
    }

    return itens.filter((v) => v.situacao === 'VIGENTE' && v.dataPublicacao)
  }

  async function mapaDaVersao(versaoId, signal) {
    const { data } = await cliente.get(`/api/v1/mapa/${versaoId}`, { signal })
    const lista = Array.isArray(data) ? data : Array.isArray(data?.imoveis) ? data.imoveis : []
    return lista.map(normalizarImovel)
  }

  return {
    async listarMapa({ signal } = {}) {
      const versoes = await versoesVigentes(signal)

      // Teto de 20 versoes vigentes: sao 7 indicadores, entao sobra.
      const mapas = await Promise.all(
        versoes.slice(0, 20).map((v) => mapaDaVersao(v.id, signal).catch(() => [])),
      )

      return fundir(mapas.flat())
    },

    async buscarImovel(car, { signal } = {}) {
      if (typeof car !== 'string' || !car.trim()) {
        throw new Error('Informe o código CAR do imóvel.')
      }

      const codigoCar = car.trim()
      const imovel = (await this.listarMapa({ signal })).find((item) => item.codigoCar === codigoCar)

      if (!imovel) {
        throw new Error('Nenhum resultado publicado para este imóvel.')
      }

      return imovel
    },
  }
}

export const mapaIndicadoresService = criarMapaIndicadoresService()