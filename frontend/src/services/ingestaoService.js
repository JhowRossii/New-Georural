
import api from './api'

export function validarConjuntoIngestao(valor) {
  const id = String(valor ?? '').trim()

  if (
    !/^[1-9]\d*$/.test(id) ||
    (
      typeof valor === 'number' &&
      !Number.isSafeInteger(valor)
    )
  ) {
    throw new Error('Selecione um conjunto válido.')
  }

  return id
}

export function consultaIngestaoCancelada(erro) {
  return (
    erro?.code === 'ERR_CANCELED' ||
    ['CanceledError', 'AbortError'].includes(erro?.name)
  )
}

export function mensagemErroIngestao(erro, envio = false) {
  if (typeof erro === 'string') {
    return erro.trim() || 'Não foi possível concluir a operação.'
  }

  const status = erro?.response?.status

  if (
    ['ECONNABORTED', 'ETIMEDOUT'].includes(erro?.code) ||
    status === 408 ||
    status === 504
  ) {
    return envio
      ? 'O tempo de resposta terminou. Confira os arquivos recebidos antes de reenviar.'
      : 'A consulta demorou mais que o permitido. Tente novamente.'
  }

  if (erro?.isAxiosError && !erro.response) {
    return envio
      ? 'A conexão foi interrompida. Confira o recebimento antes de reenviar.'
      : 'Não foi possível conectar ao backend.'
  }

  if (status === 401 || status === 403) {
    return 'Você não possui autorização para esta operação.'
  }

  if (status === 413) {
    return 'Os arquivos excedem o tamanho permitido pelo servidor.'
  }

  const dados = erro?.response?.data
  const mensagem = dados?.mensagem ?? dados?.message

  if (
    status >= 400 &&
    status < 500 &&
    typeof mensagem === 'string' &&
    mensagem.trim()
  ) {
    return mensagem.trim()
  }

  if (status === 404) {
    return 'O conjunto ou o serviço solicitado não foi encontrado.'
  }

  if (status >= 500) {
    return envio
      ? 'O servidor falhou. Confira o recebimento antes de reenviar.'
      : 'O servidor não conseguiu concluir a consulta.'
  }

  return erro?.message || 'Não foi possível concluir a operação.'
}

async function executar(operacao, envio = false) {
  try {
    return await operacao()
  } catch (erro) {
    if (consultaIngestaoCancelada(erro)) throw erro

    throw new Error(mensagemErroIngestao(erro, envio), {
      cause: erro,
    })
  }
}

export function competenciaValida(valor) {
  return /^\d{4}(-(0[1-9]|1[0-2]))?$/.test(String(valor ?? '').trim())
}

export const ingestaoService = {
  enviarUpload(conjuntoId, arquivosRecebidos, competencia) {
    return executar(async () => {
      const id = validarConjuntoIngestao(conjuntoId)
      const arquivos = Array.isArray(arquivosRecebidos)
        ? arquivosRecebidos : [arquivosRecebidos]
      if (!arquivos.length || arquivos.some(a => !(a instanceof File))) {
        throw new Error('Selecione pelo menos um arquivo válido.')
      }
      if (!competenciaValida(competencia)) throw new Error('Informe a competência no formato AAAA ou AAAA-MM.')
      const corpo = new FormData()
      corpo.append('competencia', String(competencia).trim())
      arquivos.forEach(a => corpo.append('arquivos', a))
      const { data } = await api.post(
        `/api/v1/conjuntos/${id}/arquivos`, corpo, { timeout: 120000 },
      )
      const situacoes = ['ACEITO', 'DUPLICADO', 'FORMATO_RECUSADO', 'ARQUIVO_VAZIO', 'RECUSADO', 'ERRO']
      if (String(data?.conjuntoId) !== id || data.total !== arquivos.length ||
          !Array.isArray(data.arquivos) || data.arquivos.length !== arquivos.length ||
          data.arquivos.some(a => !a || !situacoes.includes(a.situacao) ||
            (a.situacao === 'ACEITO' && a.arquivoId == null))) {
        throw new Error('Confirmação de upload inválida. Confira o acervo antes de reenviar.')
      }
      return data.arquivos.map(a => ({ ...a, aceito: a.situacao === 'ACEITO' }))
    }, true)
  },
}
