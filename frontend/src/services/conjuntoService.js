import api from './api'

import {
  texto,
  validarId,
  validarCampo,
  exigirFormularioValido,
} from './cadastroService'

// Todas as listas abaixo espelham os CHECK da V003. O back recusa
// qualquer valor fora delas, entao a tela nao tem como inventar um.

export const periodicidades = [
  { valor: 'DIARIA', nome: 'Diária' },
  { valor: 'SEMANAL', nome: 'Semanal' },
  { valor: 'MENSAL', nome: 'Mensal' },
  { valor: 'TRIMESTRAL', nome: 'Trimestral' },
  { valor: 'ANUAL', nome: 'Anual' },
  { valor: 'SOB_DEMANDA', nome: 'Sob demanda' },
  { valor: 'UNICA', nome: 'Carga única' },
]

export const formasDeEntrada = [
  { valor: 'UPLOAD', nome: 'Upload', ajuda: 'Alguém envia o arquivo pelo portal.' },
  { valor: 'API', nome: 'API', ajuda: 'O sistema busca sozinho no endereço da fonte.' },
  { valor: 'AMBOS', nome: 'Ambos', ajuda: 'Busca sozinho e aceita envio manual.' },
]

export const coberturas = [
  { valor: 'NACIONAL', nome: 'Nacional' },
  { valor: 'ESTADUAL', nome: 'Estadual' },
  { valor: 'MUNICIPAL', nome: 'Municipal' },
]

export const sistemasReferencia = [
  { valor: 4674, nome: 'SIRGAS 2000 (EPSG:4674)' },
  { valor: 31982, nome: 'SIRGAS 2000 / UTM 22S (EPSG:31982)' },
  { valor: 4326, nome: 'WGS 84 (EPSG:4326)' },
  { valor: 4618, nome: 'SAD 69 (EPSG:4618)' },
]

export const formatosDeApi = [
  { valor: 'GEOJSON', nome: 'GeoJSON' },
  { valor: 'JSON', nome: 'JSON' },
  { valor: 'CSV', nome: 'CSV' },
  { valor: 'WFS', nome: 'WFS / GML' },
]

// Dois estados: o cadastro nao passa por aprovacao. O conjunto nasce
// valendo e arquivar e como aposenta-lo sem apagar nada.
export const situacoes = [
  { valor: 'ATIVO', nome: 'Em uso', tom: 'sucesso' },
  { valor: 'ARQUIVADO', nome: 'Arquivado', tom: 'inativo' },
]

const transicoes = {
  ATIVO: ['ARQUIVADO'],
  ARQUIVADO: ['ATIVO'],
}

export function situacaoDe(valor) {
  return situacoes.find((item) => item.valor === valor)
    ?? { valor, nome: valor || '—', tom: 'neutro' }
}

export function destinosDaSituacao(valor) {
  return (transicoes[valor] ?? []).map(situacaoDe)
}

export function aceitaApi(formaEntrada) {
  return formaEntrada === 'API' || formaEntrada === 'AMBOS'
}

function mesmoId(a, b) {
  return a != null && b != null && String(a) === String(b)
}

// Um conjunto e o par fonte + tipo. O banco garante isso com
// uk_conjunto_fonte_tipo; aqui so antecipamos o aviso.
export function tiposDisponiveis(tipos, conjuntos, fonteId, emEdicao = null) {
  if (fonteId == null || fonteId === '') return []

  return tipos.filter(
    (tipo) =>
      mesmoId(tipo.id, emEdicao?.tipoId) ||
      !conjuntos.some(
        (conjunto) =>
          mesmoId(conjunto.fonteId, fonteId) &&
          mesmoId(conjunto.tipoId, tipo.id),
      ),
  )
}

export function nomeSugerido(tipo, fonte) {
  if (!tipo) return ''
  return fonte?.sigla ? `${tipo.nome} — ${fonte.sigla}` : tipo.nome
}

export function criarFormularioConjunto(conjunto = null, fonteId = '') {
  return {
    id: conjunto?.id ?? null,
    fonteId: conjunto?.fonteId ?? fonteId ?? '',
    tipoId: conjunto?.tipoId ?? '',
    nome: conjunto?.nome ?? '',
    descricao: conjunto?.descricao ?? '',
    srs: conjunto?.srs ?? 4674,
    cobertura: conjunto?.cobertura ?? 'NACIONAL',
    periodicidade: conjunto?.periodicidade ?? 'SOB_DEMANDA',
    formaEntrada: conjunto?.formaEntrada ?? 'UPLOAD',
    apiEndpoint: conjunto?.apiEndpoint ?? '',
    apiFormato: conjunto?.apiFormato ?? 'GEOJSON',
  }
}

function validarEntrada(erros, dados) {
  if (!formasDeEntrada.some((item) => item.valor === dados.formaEntrada)) {
    erros.formaEntrada = 'Escolha como o dado vai chegar.'
    return
  }

  if (!aceitaApi(dados.formaEntrada)) return

  const endereco = texto(dados.apiEndpoint)

  if (!endereco) {
    erros.apiEndpoint = 'Informe o endereço de onde o dado será buscado.'
  } else if (endereco.length > 500) {
    erros.apiEndpoint = 'Utilize no máximo 500 caracteres.'
  } else {
    try {
      const url = new URL(endereco)

      if (!['http:', 'https:'].includes(url.protocol) || !url.hostname) {
        throw new Error('protocolo')
      }

      if (url.username || url.password) {
        erros.apiEndpoint =
          'Não coloque usuário e senha no endereço; eles ficariam gravados em texto puro.'
      }
    } catch {
      erros.apiEndpoint = 'Informe um endereço começando com http:// ou https://.'
    }
  }

  if (!formatosDeApi.some((item) => item.valor === dados.apiFormato)) {
    erros.apiFormato = 'Selecione o formato que a API devolve.'
  }
}

export function validarConjunto(dados, fontes = [], tipos = [], conjuntos = []) {
  const erros = {}

  const fonte = fontes.find((item) => mesmoId(item.id, dados.fonteId))

  if (!fonte) {
    erros.fonteId = 'Selecione a fonte que produz este dado.'
  } else if (!fonte.ativa) {
    erros.fonteId = 'Essa fonte está desativada. Reative-a antes de usá-la.'
  }

  if (!tipos.some((item) => mesmoId(item.id, dados.tipoId))) {
    erros.tipoId = 'Selecione o tipo de camada.'
  }

  validarCampo(erros, 'nome', dados.nome, 160, true)
  validarCampo(erros, 'descricao', dados.descricao, 400, false)

  if (!sistemasReferencia.some((item) => item.valor === Number(dados.srs))) {
    erros.srs = 'Selecione o sistema de referência da origem.'
  }

  if (!coberturas.some((item) => item.valor === dados.cobertura)) {
    erros.cobertura = 'Selecione a abrangência do dado.'
  }

  if (!periodicidades.some((item) => item.valor === dados.periodicidade)) {
    erros.periodicidade = 'Selecione de quanto em quanto tempo o dado é atualizado.'
  }

  if (
    conjuntos.some(
      (item) =>
        !mesmoId(item.id, dados.id) &&
        mesmoId(item.fonteId, dados.fonteId) &&
        mesmoId(item.tipoId, dados.tipoId),
    )
  ) {
    erros.tipoId = 'Essa fonte já tem um conjunto desse tipo cadastrado.'
  }

  validarEntrada(erros, dados)

  return erros
}

export function prepararConjunto(dados, fontes = [], tipos = [], conjuntos = []) {
  exigirFormularioValido(validarConjunto(dados, fontes, tipos, conjuntos))

  const comApi = aceitaApi(dados.formaEntrada)

  return {
    fonteId: validarId(dados.fonteId),
    tipoId: validarId(dados.tipoId),
    nome: texto(dados.nome),
    descricao: texto(dados.descricao) || null,
    srs: Number(dados.srs),
    cobertura: dados.cobertura,
    periodicidade: dados.periodicidade,
    formaEntrada: dados.formaEntrada,
    apiEndpoint: comApi ? texto(dados.apiEndpoint) : null,
    apiFormato: comApi ? dados.apiFormato : null,
  }
}

export function adaptarConjunto(dado) {
  if (!dado || typeof dado.situacao !== 'string') {
    throw new Error('A API retornou um conjunto inválido.')
  }

  return {
    id: validarId(dado.id),
    fonteId: validarId(dado.fonteId),
    fonteNome: texto(dado.fonteNome),
    fonteSigla: texto(dado.fonteSigla),
    tipoId: validarId(dado.tipoId),
    tipoCodigo: texto(dado.tipoCodigo),
    tipoNome: texto(dado.tipoNome),
    nome: texto(dado.nome),
    descricao: dado.descricao ?? null,
    srs: Number(dado.srs),
    cobertura: texto(dado.cobertura),
    periodicidade: texto(dado.periodicidade),
    formaEntrada: texto(dado.formaEntrada),
    apiEndpoint: dado.apiEndpoint ?? null,
    apiFormato: dado.apiFormato ?? null,
    situacao: dado.situacao,
    cadastradoPor: texto(dado.cadastradoPor) || '—',
    cadastradoEm: dado.cadastradoEm ?? null,
  }
}

export const conjuntoService = {
  async listar({ signal } = {}) {
    const { data } = await api.get('/api/v1/conjuntos', { signal })

    if (!Array.isArray(data?.itens)) {
      throw new Error('A API retornou uma lista de conjuntos inválida.')
    }

    return data.itens.map(adaptarConjunto)
  },

  async salvar(dados, fontes = [], tipos = [], conjuntos = []) {
    const corpo = prepararConjunto(dados, fontes, tipos, conjuntos)

    const { data } = dados.id == null
      ? await api.post('/api/v1/conjuntos', corpo)
      : await api.put(`/api/v1/conjuntos/${validarId(dados.id)}`, corpo)

    return adaptarConjunto(data)
  },

  async alterarSituacao(conjunto, situacao) {
    if (!(transicoes[conjunto.situacao] ?? []).includes(situacao)) {
      throw new Error(
        `Um conjunto ${situacaoDe(conjunto.situacao).nome.toLowerCase()} ` +
        `não pode passar para ${situacaoDe(situacao).nome.toLowerCase()}.`,
      )
    }

    const { data } = await api.patch(
      `/api/v1/conjuntos/${validarId(conjunto.id)}/situacao`,
      { situacao },
    )

    return adaptarConjunto(data)
  },

  async testarApi({ endpoint, formato }) {
    const { data } = await api.post('/api/v1/conjuntos/testar-api', {
      endpoint: texto(endpoint),
      formato,
    })

    return data
  },
}
