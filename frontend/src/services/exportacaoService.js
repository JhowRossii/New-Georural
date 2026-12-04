import api from './api'

// US#27 - baixar os resultados de uma versao publicada.
// GET /api/v1/versoes/{id}/download?formato=CSV|JSON|GEOJSON&separador=,
// O backend recusa versao nao publicada e formato fora dos tres.

export const FORMATOS = [
  { id: 'CSV', rotulo: 'CSV', extensao: 'csv', ajuda: 'Abre direto no Excel e no LibreOffice.' },
  { id: 'JSON', rotulo: 'JSON', extensao: 'json', ajuda: 'Para consumir em outro sistema.' },
  { id: 'GEOJSON', rotulo: 'GeoJSON', extensao: 'geojson', ajuda: 'Abre no QGIS com a geometria.' },
]

export const SEPARADORES = [
  { id: ',', rotulo: 'Vírgula  ,' },
  { id: ';', rotulo: 'Ponto e vírgula  ;' },
  { id: '\t', rotulo: 'Tabulação' },
]

export function mensagemErroExportacao(erro) {
  const status = erro?.response?.status

  if (status === 401) return 'Sua sessão expirou. Entre novamente para baixar.'
  if (status === 403) return 'Seu perfil não tem permissão para baixar resultados.'
  if (status === 404) return 'A versão solicitada não foi encontrada.'
  if (status === 409) return 'Esta versão ainda não foi publicada, então não pode ser baixada.'
  if (erro?.code === 'ECONNABORTED') return 'O download demorou demais. Tente novamente.'
  if (erro?.isAxiosError && !erro.response) return 'Não foi possível acessar o backend.'

  return erro?.response?.data?.mensagem || erro?.message || 'Não foi possível baixar o arquivo.'
}

function nomeDoCabecalho(cabecalho, padrao) {
  const achado = /filename="([^"]+)"/.exec(String(cabecalho ?? ''))
  return achado ? achado[1] : padrao
}

export const exportacaoService = {
  async listarPublicadas({ signal } = {}) {
    const { data } = await api.get('/api/v1/versoes', { signal })
    const itens = Array.isArray(data?.itens) ? data.itens : data

    if (!Array.isArray(itens)) throw new Error('O backend retornou uma lista de versões inválida.')

    return itens
      .filter((v) => v.dataPublicacao)
      .sort((a, b) => String(b.dataPublicacao).localeCompare(String(a.dataPublicacao)))
  },

  async baixar(versaoId, formato, separador = ',') {
    const id = String(versaoId ?? '').trim()
    if (!/^[1-9]\d*$/.test(id)) throw new Error('Selecione uma versão.')

    const escolhido = String(formato ?? '').toUpperCase()
    if (!FORMATOS.some((f) => f.id === escolhido)) throw new Error('Escolha CSV, JSON ou GeoJSON.')

    const resposta = await api.get(`/api/v1/versoes/${id}/download`, {
      params: { formato: escolhido, separador: escolhido === 'CSV' ? separador : ',' },
      responseType: 'blob',
      timeout: 600000,
    })

    const extensao = FORMATOS.find((f) => f.id === escolhido).extensao

    return {
      conteudo: resposta.data,
      nome: nomeDoCabecalho(
        resposta.headers?.['content-disposition'],
        `georural-versao-${id}.${extensao}`,
      ),
      bytes: resposta.data?.size ?? 0,
    }
  },
}