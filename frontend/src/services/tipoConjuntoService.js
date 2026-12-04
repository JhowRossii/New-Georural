import api from './api'

// Os dez tipos vivem na tabela TIPO_CONJUNTO. Nada de lista fixa aqui:
// o front antigo chumbava os dez codigos e tres deles ja nao batiam com
// o banco (IMOVEL, VEGETACAO e MALHA_MUNICIPAL).

// Nome de arquivo em lingua de gente. O banco guarda a sigla.
const nomesDeFormato = {
  SHP: 'Shapefile (.shp)',
  GPKG: 'GeoPackage (.gpkg)',
  GEOJSON: 'GeoJSON (.geojson)',
  CSV: 'CSV (.csv)',
  TIF: 'GeoTIFF (.tif)',
}

function listaDeTextos(valor, campo, codigo) {
  if (!Array.isArray(valor)) {
    throw new Error(
      `O tipo ${codigo} veio sem a lista de ${campo}.`,
    )
  }

  return valor.map((item) => String(item).trim().toUpperCase())
}

export function adaptarTipo(dado) {
  const codigo = String(dado?.codigo ?? '').trim()

  if (!codigo || !String(dado?.nome ?? '').trim()) {
    throw new Error('A API retornou um tipo de conjunto inválido.')
  }

  return {
    id: dado.id,
    codigo,
    nome: String(dado.nome).trim(),
    formatos: listaDeTextos(dado.formatos, 'formatos', codigo),
    indicadores: listaDeTextos(dado.indicadores, 'indicadores', codigo),
  }
}

// "Aceita Shapefile (.shp) ou GeoPackage (.gpkg)."
export function fraseDeFormatos(tipo) {
  const nomes = (tipo?.formatos ?? []).map(
    (sigla) => nomesDeFormato[sigla] ?? sigla,
  )

  if (!nomes.length) return ''

  const lista = nomes.length === 1
    ? nomes[0]
    : `${nomes.slice(0, -1).join(', ')} ou ${nomes.at(-1)}`

  return `Aceita ${lista}.`
}

// "Alimenta os indicadores IAPP e ICV." Ajuda o operador a entender por
// que aquele tipo importa, sem abrir manual nenhum.
export function fraseDeIndicadores(tipo) {
  const siglas = tipo?.indicadores ?? []

  if (!siglas.length) return ''
  if (siglas.includes('TODOS')) return 'Alimenta todos os indicadores.'
  if (siglas.includes('AGREGACAO')) {
    return 'Usado para agregar os resultados por município.'
  }

  const lista = siglas.length === 1
    ? siglas[0]
    : `${siglas.slice(0, -1).join(', ')} e ${siglas.at(-1)}`

  return `Alimenta ${siglas.length === 1 ? 'o indicador' : 'os indicadores'} ${lista}.`
}

export const tipoConjuntoService = {
  async listar({ signal } = {}) {
    const { data } = await api.get('/api/v1/tipos-conjunto', { signal })

    if (!Array.isArray(data?.itens) || !data.itens.length) {
      throw new Error(
        'A API não retornou os tipos de conjunto. Sem eles não é ' +
        'possível cadastrar um conjunto.',
      )
    }

    return data.itens.map(adaptarTipo)
  },
}
