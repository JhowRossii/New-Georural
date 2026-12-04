import api from './api'

// US#12 - lista de imoveis. As rotas /api/imoveis nao existem na API
// nova. O que existe e a consulta de indicadores, que ja devolve uma
// linha por imovel com municipio, area de referencia e versao:
//   GET /api/v1/indicadores/resultados

function normalizar(linha) {
  return {
    ...linha,
    codigoCar: linha.imovel,
    car: linha.imovel,
    municipio: linha.municipio || 'Não informado',
    areaTotal: linha.areaBaseHa ?? null,
    versaoId: linha.versaoId,
  }
}

async function pagina(params, signal) {
  const { data } = await api.get('/api/v1/indicadores/resultados', { signal, params })

  if (!data || !Array.isArray(data.itens)) {
    throw new Error('A API retornou uma lista de imóveis inválida.')
  }

  return data
}

export const imovelService = {
  async listar({ signal, municipio = '', busca = '' } = {}) {
    const vistos = new Map()
    let p = 0

    // Teto de 10 paginas: a tela e uma lista, nao um extrator.
    while (p < 10) {
      const resposta = await pagina(
        {
          municipio: municipio || undefined,
          imovel: busca || undefined,
          pagina: p,
          tamanho: 200,
        },
        signal,
      )

      for (const linha of resposta.itens) {
        if (!vistos.has(linha.imovel)) vistos.set(linha.imovel, normalizar(linha))
      }

      p += 1
      if (resposta.ultima || p >= (resposta.totalPaginas ?? 1)) break
    }

    return [...vistos.values()]
  },

  async detalhe(car, { signal } = {}) {
    const codigo = String(car ?? '').trim()
    if (!codigo) throw new Error('Informe o código CAR do imóvel.')

    const resposta = await pagina({ imovel: codigo, pagina: 0, tamanho: 50 }, signal)
    const linhas = resposta.itens.filter((l) => l.imovel === codigo)

    if (!linhas.length) throw new Error('Nenhum resultado publicado para este imóvel.')

    return { ...normalizar(linhas[0]), indicadores: linhas.map(normalizar) }
  },
}