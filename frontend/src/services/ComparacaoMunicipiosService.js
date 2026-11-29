import api from './api'
import { requisitar } from './requisicao'

// US#21 - comparacao de municipios, no contrato /api/v1.
//
// O back mudou para melhor aqui: MunicipioIndicadorResponse ja devolve
// "sentido", "ordenacao" e "faixaNaQualidade" prontos. A regra de "pior
// primeiro troca de lado conforme o indicador" agora e decidida no
// servidor -- a tela so desenha o que chegou, na ordem que chegou.

export const ORDENACOES = [
  { valor: 'PIOR_PRIMEIRO', rotulo: 'Pior primeiro' },
  { valor: 'MELHOR_PRIMEIRO', rotulo: 'Melhor primeiro' },
  { valor: 'NOME', rotulo: 'Nome (A–Z)' },
  { valor: 'MAIS_IMOVEIS', rotulo: 'Mais imóveis' },
]

export const QUANTIDADES_FAIXAS = [3, 5, 7]

export const QTD_FAIXAS_PADRAO = 5

export const ehPercentual = (indicador) => indicador?.unidade === '%'

const numero = (v) => (v === null || v === undefined ? null : Number(v))

function rotuloDaVersao(v) {
  const partes = [`#${v.id}`, v.competencia].filter(Boolean)
  return partes.join(' · ') + (v.situacao === 'VIGENTE' ? ' (vigente)' : '')
}

function montarPior(resposta, linhas) {
  const resumo = resposta.resumo
  if (!resumo || resumo.minimo === null || resumo.maximo === null) {
    return { valor: null, municipio: null }
  }

  // O sentido vem do back: em IRL valor alto e bom, em IAE valor alto e
  // o problema. Por isso "pior" ora e o minimo, ora e o maximo.
  const valor = resposta.sentido === 'MAIOR_MELHOR'
    ? numero(resumo.minimo)
    : numero(resumo.maximo)

  const municipio = linhas.find((l) => l.temDados && Math.abs(l.valor - valor) < 1e-9)

  return { valor, municipio: municipio?.nome ?? null }
}

function montarFaixas(resposta) {
  return {
    lista: (resposta.faixas ?? []).map((f) => ({
      ordem: f.ordem,
      rotulo: f.rotulo,
      qtd: f.municipios,
      pos: f.faixaNaQualidade,
    })),
    min: numero(resposta.resumo?.minimo),
    max: numero(resposta.resumo?.maximo),
    origem: null,
    estrategia: resposta.escala ?? 'INTERVALO',
  }
}

function montarLinhas(municipios, faixas) {
  const rotuloDaFaixa = new Map(faixas.lista.map((f) => [f.ordem, f.rotulo]))

  return (municipios ?? []).map((m) => ({
    municipioId: m.codigoIbge,
    ibge: m.codigoIbge,
    nome: m.nome,
    uf: m.uf,
    areaHa: numero(m.areaBaseHa),
    temDados: (m.imoveis ?? 0) > 0,
    valor: numero(m.mediaPct),
    imoveis: numero(m.imoveis),
    // O back novo nao conta "conformes" por municipio: conformidade e
    // situacao de indicador, e cada indicador tem a sua. A tela deixa
    // de mostrar essa coluna em vez de inventar um numero.
    conformes: null,
    pctConf: null,
    ha: numero(m.somaHa),
    faixa: m.faixa,
    faixaRotulo: rotuloDaFaixa.get(m.faixa) ?? null,
    posicao: m.ranking,
    pos: m.faixaNaQualidade,
  }))
}

export function filtrarMunicipios(linhas, busca) {
  const termo = busca.trim().toLowerCase()
  if (!termo) return linhas

  return linhas.filter((l) =>
    String(l.nome || '').toLowerCase().includes(termo) || String(l.ibge || '').includes(termo)
  )
}

export function rotaDoMapa({ sigla, versaoId, municipio }) {
  return {
    path: '/mapa-indicadores',
    query: {
      indicador: sigla,
      versaoId: versaoId || undefined,
      ibge: municipio.ibge,
    },
  }
}

export const comparacaoMunicipiosService = {

  // Os indicadores saem de /indicadores/filtros, que lista TODOS os que
  // tem resultado publicado -- e nao os quatro fixos de antes.
  async carregarIndicadores() {
    const dados = await requisitar(async () =>
      (await api.get('/api/v1/indicadores/filtros')).data)

    return (dados?.indicadores ?? []).map((sigla) => ({
      sigla,
      nome: sigla,
      unidade: null,
    }))
  },

  async carregarVersoes(sigla) {
    const dados = await requisitar(async () =>
      (await api.get('/api/v1/indicadores/filtros')).data)

    return (dados?.versoes ?? [])
      .filter((v) => v.indicador === sigla && v.situacao !== 'RASCUNHO')
      .sort((a, b) => b.id - a.id)
      .map((v) => ({ id: v.id, rotulo: rotuloDaVersao(v) }))
  },

  async consultar({ sigla, versaoId, ordenacao, qtdFaixas }) {
    const resposta = await requisitar(async () => {
      const { data } = await api.get(
        `/api/v1/indicadores/${encodeURIComponent(sigla)}/municipios`,
        {
          params: { versaoId: versaoId || undefined, ordenacao, faixas: qtdFaixas },
          timeout: 60000,
        },
      )
      return data
    })

    const faixasInfo = montarFaixas(resposta)
    const linhas = montarLinhas(resposta.municipios, faixasInfo)
    const pior = montarPior(resposta, linhas)

    return {
      indicador: {
        sigla: resposta.indicador,
        nome: resposta.nome,
        sentido: resposta.sentido,
        unidade: resposta.unidade,
      },
      resumo: {
        totalMunicipios: resposta.resumo?.total ?? 0,
        comDados: resposta.resumo?.comDados ?? 0,
        semDados: resposta.resumo?.semDados ?? 0,
        piorValor: pior.valor,
        piorMunicipio: pior.municipio,
        // O back nao calcula mediana; a media esta disponivel e e o que
        // a tela passa a mostrar.
        mediana: null,
        media: numero(resposta.resumo?.media),
      },
      faixasInfo,
      linhas,
      avisos: [],
    }
  },
}