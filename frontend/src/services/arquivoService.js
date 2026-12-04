import api from './api'

// Acervo da zona bruta, no contrato /api/v1.
//
// Duas mudancas de contrato que a tela sente:
//   1. O envio aceita VARIOS arquivos numa requisicao so
//      (@RequestParam "arquivos"), e devolve o desfecho de cada um --
//      aceito, duplicado, formato recusado, vazio. Antes era um por
//      requisicao e essa informacao se perdia. E a US#34 de graca.
//   2. Nao existe listagem global: so por conjunto. Ver o comentario
//      de listarDeTodos abaixo.

function validarId(valor) {
  const id = String(valor ?? '').trim()

  if (!/^[1-9]\d*$/.test(id) || (typeof valor === 'number' && !Number.isSafeInteger(valor))) {
    throw new Error('Informe um identificador válido.')
  }

  return id
}

function itens(data) {
  if (Array.isArray(data)) return data
  if (Array.isArray(data?.itens)) return data.itens
  return []
}

export function prepararArquivosUpload(arquivos) {
  const lista = Array.from(arquivos ?? [])

  if (!lista.length) {
    throw new Error('Selecione pelo menos um arquivo.')
  }

  for (const arquivo of lista) {
    if (!(arquivo instanceof File) || !arquivo.size) {
      throw new Error('Selecione arquivos que não estejam vazios.')
    }

    if (!/\.(zip|gpkg|geojson|json|csv|xml)$/i.test(arquivo.name)) {
      throw new Error(
        `Formato não aceito: ${arquivo.name}. Envie .zip, .gpkg, .geojson, .json, .csv ou .xml.`,
      )
    }
  }

  return lista
}

// Paliativo: a API nova nao tem rota de listagem global de arquivos, e
// duas telas precisam de uma. Varre os conjuntos e junta. Teto de 100
// conjuntos e 200 arquivos por conjunto para nao virar varredura
// infinita; quando existir /api/v1/arquivos, isto some.
export async function listarDeTodos({ signal } = {}) {
  const { data: resposta } = await api.get('/api/v1/conjuntos', {
    params: { tamanho: 100 },
    signal,
  })

  if (!Array.isArray(resposta?.itens) && !Array.isArray(resposta)) throw new Error('Resposta inválida dos conjuntos.')
  const conjuntos = itens(resposta)
  const todos = []

  for (const conjunto of conjuntos) {
    let pagina = 0
    while (true) {
      const { data } = await api.get(`/api/v1/conjuntos/${conjunto.id}/arquivos`, {
        params: { pagina, tamanho: 200 }, signal,
      })
      if (!Array.isArray(data?.itens)) throw new Error('Resposta inválida do acervo.')
      for (const arquivo of data.itens) {
        todos.push({ ...arquivo, conjuntoId: conjunto.id, conjuntoNome: conjunto.nome,
          fonteSigla: conjunto.fonteSigla, tipoCodigo: conjunto.tipoCodigo })
      }
      if (data.ultima === true || pagina + 1 >= data.totalPaginas) break
      if (!Number.isInteger(data.totalPaginas) || !data.itens.length) throw new Error('Paginação inválida do acervo.')
      pagina++
    }
  }

  return todos
}

export const arquivoService = {
  // A assinatura antiga era listar(nome, situacao). Os dois filtros
  // nao existem mais no servidor; a filtragem passa a ser na tela,
  // sobre a lista ja carregada.
  async listar(_nome, _situacao, { signal } = {}) {
    return listarDeTodos({ signal })
  },

  async porConjunto(conjuntoId, { competencia, pagina, tamanho, signal } = {}) {
    const { data } = await api.get(
      `/api/v1/conjuntos/${validarId(conjuntoId)}/arquivos`,
      { params: { competencia, pagina, tamanho }, signal },
    )
    return data
  },

  async detalhe(id, { signal } = {}) {
    const { data } = await api.get(`/api/v1/arquivos/${validarId(id)}`, { signal })
    return data
  },

  // Um POST so, com todos os arquivos. Devolve RespostaDoEnvio, que
  // tem totais e o desfecho de cada arquivo; o retorno mantem o
  // formato de lista que as telas ja esperavam, e o objeto inteiro fica
  // em .resposta para quem quiser os totais.
  async enviar(arquivos, { conId, competencia, signal } = {}) {
    const conjuntoId = validarId(conId)

    const itensEnvio = arquivos instanceof Blob ? [arquivos] : Array.from(arquivos ?? [])

    if (!itensEnvio.length || itensEnvio.some((a) => !(a instanceof Blob) || !a.size)) {
      throw new Error('Selecione arquivos que não estejam vazios.')
    }

    const formData = new FormData()
    for (const arquivo of itensEnvio) {
      formData.append('arquivos', arquivo)
    }
    if (competencia) formData.append('competencia', competencia)

    const { data } = await api.post(
      `/api/v1/conjuntos/${conjuntoId}/arquivos`,
      formData,
      // Teto alto de proposito: um pacote estadual do SICAR passa de
      // 1 GB e o servidor aceita ate 2 GB.
      { signal, timeout: 1800000 },
    )

    const lista = data?.arquivos ?? []
    lista.resposta = data
    return lista
  },

  async baixarOriginal(id, { signal } = {}) {
    const { data } = await api.get(`/api/v1/arquivos/${validarId(id)}/download`, {
      signal,
      responseType: 'blob',
      timeout: 1800000,
    })
    return data
  },

  // Mesma porta do enviar: o fluxo de ingestao e o de upload viraram um
  // so no back novo.
  async enviarIngestao(arquivos, conjuntoId, { competencia, signal } = {}) {
    prepararArquivosUpload(arquivos)
    return this.enviar(arquivos, { conId: conjuntoId, competencia, signal })
  },

  async processar(id, { signal } = {}) {
    const { data } = await api.post(
      `/api/v1/arquivos/${validarId(id)}/processar`,
      undefined,
      { signal, timeout: 600000 },
    )
    return data
  },

  async conteudo(id, { pagina, tamanho, signal } = {}) {
    const { data } = await api.get(`/api/v1/arquivos/${validarId(id)}/conteudo`, {
      params: { pagina, tamanho },
      signal,
    })
    return data
  },
}