import api from './api'

// Endpoints dedicados da zona tratada (US09).
// US#09. A API nova nao tem rota "zona tratada". O que existe:
//   GET /api/v1/operacao/execucoes            -> as execucoes
//   GET /api/v1/rodadas/{rodada}/tratamento   -> o resumo do tratamento
// E a chave deixou de ser um id numerico: agora e a rodada, uma string
// como georural-c1-a29.
const ROTAS = {
  lista: '/api/v1/operacao/execucoes',
  tratamento: (rodada) => `/api/v1/rodadas/${encodeURIComponent(rodada)}/tratamento`,
}
export function requisicaoZonaTratadaCancelada(erro) {
  return (
    erro?.code === 'ERR_CANCELED' || erro?.name === 'CanceledError' || erro?.name === 'AbortError'
  )
}

export function validarIdZonaTratada(valor) {
  if (typeof valor === 'number' && !Number.isSafeInteger(valor)) {
    throw new Error('O identificador informado é inválido.')
  }

  const id = String(valor ?? '').trim()

  if (!/^[1-9]\d*$/.test(id)) {
    throw new Error('Informe um identificador válido.')
  }

  return id
}

function validarLista(dados) {
  if (Array.isArray(dados)) {
    return dados
  }

  if (dados && typeof dados === 'object' && Array.isArray(dados.content)) {
    return dados
  }

  throw new Error('O backend retornou uma listagem da zona tratada inválida.')
}

function validarObjeto(dados) {
  if (!dados || typeof dados !== 'object' || Array.isArray(dados)) {
    throw new Error('O backend retornou informações de processamento inválidas.')
  }

  return dados
}

export function mensagemErroZonaTratada(erro) {
  if (requisicaoZonaTratadaCancelada(erro)) {
    return ''
  }

  if (typeof erro === 'string') {
    return erro.trim() || 'Não foi possível consultar a zona tratada.'
  }

  const status = erro?.response?.status

  if (status === 401) {
    return 'Sua sessão não está autorizada. Entre novamente no sistema.'
  }

  if (status === 403) {
    return 'Você não possui permissão para consultar a zona tratada.'
  }

  if (status === 404) {
    return 'O registro ou o serviço da zona tratada não foi encontrado.'
  }

  if (
    status === 408 ||
    status === 504 ||
    erro?.code === 'ECONNABORTED' ||
    erro?.code === 'ETIMEDOUT'
  ) {
    return 'A consulta demorou mais que o permitido. Tente novamente.'
  }

  if (status === 429) {
    return 'Muitas consultas foram realizadas. Aguarde um momento e tente novamente.'
  }

  if (erro?.isAxiosError && !erro.response) {
    return 'Não foi possível acessar o backend. Verifique a conexão e tente novamente.'
  }

  if (status >= 500) {
    return 'O servidor não conseguiu consultar a zona tratada. Tente novamente mais tarde.'
  }

  const dados = erro?.response?.data

  const mensagemServidor =
    typeof dados?.mensagem === 'string'
      ? dados.mensagem.trim()
      : typeof dados?.message === 'string'
        ? dados.message.trim()
        : ''

  if (status >= 400 && status < 500 && mensagemServidor) {
    return mensagemServidor
  }

  if (status === 400 || status === 422) {
    return 'Os parâmetros da consulta são inválidos. Confira os dados informados.'
  }

  if (!erro?.isAxiosError && typeof erro?.message === 'string' && erro.message.trim()) {
    return erro.message.trim()
  }

  return 'Não foi possível consultar a zona tratada.'
}

async function consultar(rota, { signal, params } = {}) {
  const { data } = await api.get(rota, { signal, params, timeout: 30000 })
  return data
}

async function executar(operacao) {
  try {
    return await operacao()
  } catch (erro) {
    if (requisicaoZonaTratadaCancelada(erro)) throw erro
    throw new Error(mensagemErroZonaTratada(erro), { cause: erro })
  }
}

function lista(dados) {
  const resposta = validarLista(dados)
  return Array.isArray(resposta) ? resposta : resposta.content
}

function exigirRodada(valor) {
  const rodada = String(valor ?? '').trim()
  if (!rodada) throw new Error('Informe a rodada.')
  return rodada
}

export const zonaTratadaService = {
  // As execucoes que chegaram ao TRATAMENTO sao as que passaram pela
  // zona tratada. O filtro de busca continua no front.
  listarConjuntos(filtros = {}, { signal } = {}) {
    return executar(async () => {
      const dados = await consultar(ROTAS.lista, { signal, params: { dias: 90, tamanho: 200 } })

      const itens = (Array.isArray(dados?.itens) ? dados.itens : Array.isArray(dados) ? dados : []).map(
        (item) => ({
          ...item,
          execucaoId: item.rodada,
          conjuntoNome: item.conjuntoNome ?? item.conjunto ?? '',
          situacao: item.situacao ?? item.ultimaSituacao ?? '',
        }),
      )

      const busca = String(filtros.busca ?? '').trim().toLocaleLowerCase('pt-BR')
      if (!busca) return itens

      return itens.filter((item) =>
        [item.conjuntoNome, item.fonteNome, item.tipoNome, item.competencia, item.situacao, item.rodada].some(
          (valor) => String(valor ?? '').toLocaleLowerCase('pt-BR').includes(busca),
        ),
      )
    })
  },

  // As duas consultas abaixo leem a MESMA rota: o resumo do tratamento
  // de uma rodada traz camadas e transformacoes juntas.
  consultarTransformacoes(rodada, { signal } = {}) {
    return executar(async () => {
      const dados = validarObjeto(await consultar(ROTAS.tratamento(exigirRodada(rodada)), { signal }))
      return dados.transformacoes ?? dados.camadas ?? []
    })
  },

  consultarProcessamento(rodada, { signal } = {}) {
    return executar(async () =>
      validarObjeto(await consultar(ROTAS.tratamento(exigirRodada(rodada)), { signal })),
    )
  },
}