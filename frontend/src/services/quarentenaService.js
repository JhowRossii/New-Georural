import api from './api'
import { executarConsultaQuarentena } from './quarentenaErroService'

export {
  mensagemErroQuarentena,
  requisicaoQuarentenaCancelada,
} from './quarentenaErroService'

export function validarRodadaQuarentena(valor) {
  const rodada = String(valor ?? '').trim()
  if (!/^georural-c[1-9]\d*-a[1-9]\d*$/.test(rodada) || rodada.length > 60) {
    throw new Error('Informe uma rodada válida.')
  }
  return rodada
}

export function validarIdQuarentena(valor) {
  const id = String(valor ?? '').trim()

  if (
    !/^[1-9]\d*$/.test(id) ||
    (typeof valor === 'number' && !Number.isSafeInteger(valor))
  ) {
    throw new Error('Informe um identificador válido.')
  }

  return id
}

function inteiro(valor, padrao, minimo, maximo) {
  const numero = valor ?? padrao

  if (
    !Number.isSafeInteger(numero) ||
    numero < minimo ||
    numero > maximo
  ) {
    throw new Error('Informe uma página e um tamanho de consulta válidos.')
  }

  return numero
}

export function validarPaginaQuarentena(resposta, pagina) {
  const dados = {
    content: resposta?.itens,
    number: resposta?.pagina,
    size: resposta?.tamanho,
    totalElements: resposta?.totalItens,
    totalPages: resposta?.totalPaginas,
  }
  if (
    !dados ||
    !Array.isArray(dados.content) ||
    !Number.isSafeInteger(dados.number) ||
    dados.number !== pagina ||
    !Number.isSafeInteger(dados.totalElements) ||
    dados.totalElements < 0 ||
    !Number.isSafeInteger(dados.totalPages) ||
    dados.totalPages < 0 ||
    !Number.isSafeInteger(dados.size) ||
    dados.size < 1 ||
    dados.content.length > dados.size ||
    dados.content.length > dados.totalElements ||
    (
      dados.totalPages > 0 &&
      dados.number >= dados.totalPages &&
      dados.content.length > 0
    )
  ) {
    throw new Error('O backend retornou uma página de quarentena inválida.')
  }

  return dados
}

function parametros(filtros) {
  return {
    pagina: inteiro(filtros.page, 0, 0, 2147483647),
    tamanho: inteiro(filtros.size, 20, 1, 100),
  }
}

export const quarentenaService = {
  listarExecucoes(filtros = {}, { signal } = {}) {
    return executarConsultaQuarentena(async () => {
      const params = parametros(filtros)
      if (filtros.conjuntoId != null && filtros.conjuntoId !== '') {
        params.conjunto = validarIdQuarentena(filtros.conjuntoId)
      }
      const { data } = await api.get('/api/v1/operacao/execucoes', { params, signal })
      const pagina = validarPaginaQuarentena(data, params.pagina)
      pagina.content.forEach(item => validarRodadaQuarentena(item?.rodada))
      return pagina
    })
  },

  listarRegistros(execucaoId, filtros = {}, { signal } = {}) {
    return executarConsultaQuarentena(async () => {
      const rodada = validarRodadaQuarentena(execucaoId)
      const params = parametros(filtros)
      const { data } = await api.get(`/api/v1/rodadas/${encodeURIComponent(rodada)}/quarentena`, { params, signal })
      const pagina = validarPaginaQuarentena(data, params.pagina)
      pagina.content.forEach(item => validarIdQuarentena(item?.id))
      return pagina
    })
  },

  consultarRegistro(registroId, { registro, signal } = {}) {
    return executarConsultaQuarentena(async () => {
      if (signal?.aborted) {
        const erro = new Error('Consulta cancelada.')
        erro.name = 'AbortError'
        throw erro
      }

      const id = validarIdQuarentena(registroId)

      if (!registro || validarIdQuarentena(registro.id) !== id) {
        throw new Error(
          'Selecione novamente o registro na listagem de quarentena.',
        )
      }

      return { ...registro }
    })
  },
}
