import { computed, ref } from 'vue'
import api from './api'
import { listarDeTodos } from './arquivoService'

// US#03 - processar dados, no contrato /api/v1.
//
// Duas adaptacoes que mudam o que a tela mostra, para melhor:
//
// 1. Nao ha listagem global de arquivos na API nova. A lista e montada
//    varrendo os conjuntos (listarDeTodos, no arquivoService).
//
// 2. O ArquivoBrutoResumo nao tem situacao -- e a tela vive disso. A
//    rota /api/v1/lotes/pendentes devolve, por arquivo, a ultima etapa,
//    a situacao dela e POR QUE o arquivo esta parado. Cruzando as duas,
//    a tela passa a mostrar o estado real do pipeline em vez de um
//    campo generico. Quem nao aparece em pendentes ja passou do
//    tratamento.

function validarId(valor) {
  const id = String(valor ?? '').trim()

  if (!/^[1-9]\d*$/.test(id)) {
    throw new Error('Selecione um arquivo válido.')
  }

  return id
}

function foiCancelado(erro) {
  return (
    erro?.code === 'ERR_CANCELED' ||
    erro?.name === 'CanceledError' ||
    erro?.name === 'AbortError'
  )
}

function mensagemErro(erro, envio = false) {
  const status = erro?.response?.status
  const dados = erro?.response?.data

  if (erro?.code === 'ECONNABORTED' || erro?.code === 'ETIMEDOUT') {
    return envio
      ? 'O tempo de resposta terminou. O envio pode ter sido recebido pelo servidor; confirme antes de reenviar.'
      : 'A consulta demorou mais que o permitido. Tente novamente.'
  }

  if (erro?.isAxiosError && !erro.response) {
    return envio
      ? 'A conexão foi interrompida. Confirme no servidor se o envio foi recebido antes de tentar novamente.'
      : 'Não foi possível acessar o backend. Verifique se ele está em execução.'
  }

  if (status === 401 || status === 403) {
    return 'Você não possui autorização para executar esta operação.'
  }

  const mensagem =
    typeof dados?.mensagem === 'string' ? dados.mensagem.trim()
      : typeof dados?.message === 'string' ? dados.message.trim()
        : ''

  if (status >= 400 && status < 500 && mensagem) {
    return mensagem
  }

  if (status === 404) return 'O arquivo solicitado não foi encontrado.'
  if (status === 409) return 'O arquivo não está disponível para processamento.'
  if (status >= 500) return 'O servidor não conseguiu concluir a operação.'

  if (!erro?.isAxiosError && erro?.message) {
    return erro.message
  }

  return 'Não foi possível concluir a operação.'
}

async function requisitar(operacao, envio = false) {
  try {
    return await operacao()
  } catch (erro) {
    if (foiCancelado(erro)) {
      throw erro
    }

    throw new Error(mensagemErro(erro, envio), { cause: erro })
  }
}

export function formatarData(valor) {
  if (!valor) return 'Não informado'

  const data = new Date(valor)

  if (Number.isNaN(data.getTime())) {
    return String(valor)
  }

  return data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
}

export function formatarTamanho(valor) {
  if (valor == null || valor === '') return 'Não informado'

  const bytes = Number(valor)

  if (!Number.isFinite(bytes) || bytes < 0) return 'Não informado'

  const unidades = ['B', 'KB', 'MB', 'GB', 'TB']

  let tamanho = bytes
  let indice = 0

  while (tamanho >= 1024 && indice < unidades.length - 1) {
    tamanho /= 1024
    indice++
  }

  return `${tamanho.toLocaleString('pt-BR', {
    maximumFractionDigits: indice === 0 ? 0 : 1,
  })} ${unidades[indice]}`
}

// Acrescentadas as situacoes do pipeline novo (ETAPA_EXECUCAO), que sao
// as que a rota de pendentes devolve.
export function apresentarStatus(valor) {
  const original = String(valor ?? '').trim()
  const codigo = original.toUpperCase()

  const estados = {
    AGUARDANDO: { texto: 'Aguardando', classe: 'pendente' },
    PENDENTE: { texto: 'Pendente', classe: 'pendente' },
    NAO_INICIADO: { texto: 'Não iniciado', classe: 'pendente' },
    EM_ANDAMENTO: { texto: 'Em andamento', classe: 'processando' },
    EM_PROCESSAMENTO: { texto: 'Em processamento', classe: 'processando' },
    PROCESSANDO: { texto: 'Processando', classe: 'processando' },
    CONCLUIDA: { texto: 'Concluída', classe: 'sucesso' },
    CONCLUIDO: { texto: 'Concluído', classe: 'sucesso' },
    PROCESSADO: { texto: 'Processado', classe: 'sucesso' },
    SUCESSO: { texto: 'Sucesso', classe: 'sucesso' },
    COM_RESSALVA: { texto: 'Com ressalva', classe: 'aviso' },
    ERRO: { texto: 'Erro', classe: 'erro' },
    FALHA: { texto: 'Falha', classe: 'erro' },
    FALHOU: { texto: 'Falhou', classe: 'erro' },
  }

  return estados[codigo] ?? { texto: original || 'Não informado', classe: 'pendente' }
}

// O resumo do arquivo, ja cruzado com o que o pipeline diz dele.
function adaptarArquivo(dado, pendencia) {
  if (!dado || typeof dado !== 'object') {
    throw new Error('O backend retornou um arquivo inválido.')
  }

  const situacao = pendencia
    ? (pendencia.ultimaSituacao === 'CONCLUIDA' ? 'AGUARDANDO' : (pendencia.ultimaSituacao || 'AGUARDANDO'))
    : 'NAO_INFORMADO'

  return {
    id: validarId(dado.id),
    nome: dado.nomeOriginal || 'Arquivo sem nome',
    titulo: dado.conjuntoNome || '',
    fonte: dado.fonteSigla || dado.conjuntoNome || 'Não informada',
    formato: dado.tipoConteudo || 'Não informado',
    quantidade: null,
    situacao,
    competencia: dado.competencia || '',
    enviadoPor: dado.enviadoPor || '',
    tamanho: formatarTamanho(dado.tamanhoBytes),
    recebidoEm: formatarData(dado.recebidoEm),
    // O "por que" da rota de pendentes: e a frase que diz se o arquivo
    // nunca entrou no pipeline, se parou numa etapa, ou se tem etapa
    // rodando agora.
    motivo: pendencia?.porQue || '',
    rodada: pendencia?.rodada || null,
    etapaAtual: pendencia?.ultimaEtapa || null,
    disparavel: pendencia ? pendencia.disparavel : false,
  }
}

function adaptarDetalhe(dado, conteudo) {
  return {
    id: validarId(dado.id),
    nome: dado.nomeOriginal || 'Arquivo sem nome',
    titulo: dado.conjuntoNome || '',
    fonte: dado.fonteSigla || 'Não informada',
    formato: dado.tipoConteudo || 'Não informado',
    situacao: ['TRATADA', 'PUBLICADA'].includes(dado.zonaAtual) ? 'PROCESSADO' : 'AGUARDANDO',
    zonaAtual: dado.zonaAtual || '',
    recebidoEm: formatarData(dado.recebidoEm),
    srid: null,
    tamanho: formatarTamanho(dado.tamanhoBytes),
    caminho: dado.chaveObjeto || '',
    descricao: '',
    hash: dado.hash || '',
    competencia: dado.competencia || '',
    enviadoPor: dado.enviadoPor || '',
    conjuntoId: dado.conjuntoId ?? null,

    // O que veio dentro do pacote, de /arquivos/{id}/conteudo.
    itens: (conteudo?.itens ?? []).map((item, indice) => ({
      id: String(indice + 1),
      nome: item.caminho || 'Item sem nome',
      formato: item.formato || 'Não informado',
      tamanho: formatarTamanho(item.tamanhoBytes),
      descricao: item.nivel > 0 ? `Nível ${item.nivel} do pacote` : '',
    })),
    totalItens: conteudo?.totalItens ?? 0,

    // Nao ha rota de municipios nem de imoveis por arquivo na API nova.
    // Vazios em vez de inventados: a tela esconde a secao.
    municipios: [],
    imoveis: [],

    // O historico agora e a trajetoria entre zonas do data lake
    // (US#33): bruta, quarentena, tratada, publicada.
    historico: (dado.trajetoria ?? []).map((m, indice) => ({
      etapa: m.zona || '',
      situacao: 'CONCLUIDA',
      entrada: indice,
      saida: indice + 1,
      descricao: [m.detalhe, m.responsavel, formatarData(m.ocorridoEm)]
        .filter(Boolean)
        .join(' · '),
    })),
  }
}

export const processamentoService = {
  listar({ signal } = {}) {
    return requisitar(async () => {
      const [arquivos, pendentes] = await Promise.all([
        listarDeTodos({ signal }),
        api.get('/api/v1/lotes/pendentes', { params: { limite: 200 }, signal })
          .then((r) => { if (!Array.isArray(r.data)) throw new Error('Resposta inválida das pendências.'); return r.data }),
      ])

      const porArquivo = new Map(
        pendentes.map((p) => [String(p.arquivoId), p]),
      )

      return arquivos.map((a) => adaptarArquivo(a, porArquivo.get(String(a.id))))
        .sort((a, b) => Number(b.id) - Number(a.id))
    })
  },

  detalhe(id, { signal } = {}) {
    return requisitar(async () => {
      const arquivoId = validarId(id)

      const { data } = await api.get(`/api/v1/arquivos/${arquivoId}`, {
        signal,
        timeout: 30000,
      })

      // O conteudo do pacote e outra rota. Falhar nela nao pode derrubar
      // o detalhe inteiro -- arquivo que nao e pacote simplesmente nao
      // tem conteudo.
      const conteudo = await api
        .get(`/api/v1/arquivos/${arquivoId}/conteudo`, {
          params: { tamanho: 200 },
          signal,
          timeout: 30000,
        })
        .then((r) => r.data)
        .catch(() => null)

      return adaptarDetalhe(data, conteudo)
    })
  },

  encaminhar(id) {
    return requisitar(async () => {
      const arquivoId = validarId(id)

      const { data } = await api.post('/api/v1/lotes/processar',
        { arquivoIds: [Number(arquivoId)], encerrar: true }, { timeout: 1800000 })
      const item = data?.itens?.find(i => String(i.arquivoId) === arquivoId)
      if (!item) throw new Error('Confirmação inválida do processamento. Consulte o estado antes de repetir.')
      const etapa = item.estado?.etapas?.filter(e => e.nome === item.parouEm).at(-1)
      if (item.situacao === 'FALHOU' || ['FALHOU', 'RECUSADA'].includes(etapa?.situacao)) {
        throw new Error(etapa?.mensagem || item.mensagem || 'O processamento falhou.')
      }
      if (!item.rodadaEncerrada) throw new Error(item.mensagem || 'Não foi possível confirmar o encerramento da rodada.')
      return { ...item, mensagem: item.completou ? 'Etapas automáticas concluídas.' : `Processamento interrompido em ${item.parouEm || 'etapa não informada'}. Consulte a rodada.` }
    }, true)
  },

  baixar(id) {
    return requisitar(async () => {
      const arquivoId = validarId(id)

      const { data } = await api.get(`/api/v1/arquivos/${arquivoId}/download`, {
        responseType: 'blob',
        timeout: 1800000,
      })

      return data
    })
  },
}

export function criarConsultaProcessamento() {
  const arquivos = ref([])
  const busca = ref('')
  const fonte = ref('')
  const status = ref('')

  const arquivoAtivoId = ref('')
  const arquivoAtivo = ref(null)
  const arquivosSelecionados = ref(new Set())

  const carregando = ref(false)
  const carregandoDetalhe = ref(false)

  const falhouLista = ref(false)
  const falhouDetalhe = ref(false)

  const enviando = ref(false)
  const baixando = ref(false)

  const ultimaEntrega = ref(null)
  const notificacao = ref(null)

  let consultaLista = null
  let consultaDetalhe = null
  let temporizadorNotificacao = null

  let sequencia = 0
  let destruido = false

  const fontes = computed(() =>
    [...new Set(arquivos.value.map((arquivo) => arquivo.fonte))].sort(),
  )

  const situacoes = computed(() =>
    [...new Set(arquivos.value.map((arquivo) => arquivo.situacao).filter(Boolean))].sort(),
  )

  const arquivosFiltrados = computed(() => {
    const texto = busca.value.trim().toLocaleLowerCase('pt-BR')

    return arquivos.value.filter((arquivo) => {
      const correspondeNome =
        !texto ||
        arquivo.nome.toLocaleLowerCase('pt-BR').includes(texto) ||
        arquivo.titulo.toLocaleLowerCase('pt-BR').includes(texto)

      return (
        correspondeNome &&
        (!fonte.value || arquivo.fonte === fonte.value) &&
        (!status.value || arquivo.situacao === status.value)
      )
    })
  })

  const todosVisiveisSelecionados = computed(() =>
    arquivosFiltrados.value.length > 0 &&
    arquivosFiltrados.value.every((arquivo) => arquivosSelecionados.value.has(arquivo.id)),
  )

  const algunsVisiveisSelecionados = computed(() =>
    !todosVisiveisSelecionados.value &&
    arquivosFiltrados.value.some((arquivo) => arquivosSelecionados.value.has(arquivo.id)),
  )

  const quantidadeArquivosSelecionados = computed(() => arquivosSelecionados.value.size)

  function fecharNotificacao() {
    clearTimeout(temporizadorNotificacao)
    notificacao.value = null
  }

  function notificar(tipo, mensagem) {
    if (destruido) return

    clearTimeout(temporizadorNotificacao)

    notificacao.value = { id: ++sequencia, tipo, mensagem }

    if (tipo !== 'erro') {
      temporizadorNotificacao = setTimeout(fecharNotificacao, 7000)
    }
  }

  async function abrirArquivo(id) {
    if (destruido) return

    consultaDetalhe?.abort()

    const atual = new AbortController()
    consultaDetalhe = atual

    arquivoAtivoId.value = String(id)
    arquivoAtivo.value = null

    carregandoDetalhe.value = true
    falhouDetalhe.value = false

    try {
      const detalhe = await processamentoService.detalhe(id, { signal: atual.signal })

      if (destruido || atual.signal.aborted || consultaDetalhe !== atual) return

      const resumo = arquivos.value.find(a => a.id === String(id))
      arquivoAtivo.value = { ...detalhe, situacao: resumo && resumo.situacao !== 'NAO_INFORMADO' ? resumo.situacao : detalhe.situacao }
    } catch (erro) {
      if (destruido || atual.signal.aborted || consultaDetalhe !== atual || foiCancelado(erro)) {
        return
      }

      falhouDetalhe.value = true
      notificar('erro', erro.message)
    } finally {
      if (!destruido && consultaDetalhe === atual) {
        carregandoDetalhe.value = false
        consultaDetalhe = null
      }
    }
  }

  async function carregarArquivos() {
    if (destruido || enviando.value) return

    consultaLista?.abort()

    const atual = new AbortController()
    consultaLista = atual

    carregando.value = true
    falhouLista.value = false

    try {
      const resposta = await processamentoService.listar({ signal: atual.signal })

      if (destruido || atual.signal.aborted || consultaLista !== atual) return

      arquivos.value = resposta

      const ids = new Set(resposta.map((arquivo) => arquivo.id))

      arquivosSelecionados.value = new Set(
        [...arquivosSelecionados.value].filter((id) => ids.has(id)),
      )

      if (!fontes.value.includes(fonte.value)) fonte.value = ''
      if (!situacoes.value.includes(status.value)) status.value = ''

      const proximoId = ids.has(arquivoAtivoId.value) ? arquivoAtivoId.value : resposta[0]?.id

      if (proximoId) {
        await abrirArquivo(proximoId)
      } else {
        consultaDetalhe?.abort()
        consultaDetalhe = null

        arquivoAtivoId.value = ''
        arquivoAtivo.value = null

        carregandoDetalhe.value = false
        falhouDetalhe.value = false
      }
    } catch (erro) {
      if (destruido || atual.signal.aborted || consultaLista !== atual || foiCancelado(erro)) {
        return
      }

      falhouLista.value = true
      notificar('erro', erro.message)
    } finally {
      if (!destruido && consultaLista === atual) {
        carregando.value = false
        consultaLista = null
      }
    }
  }

  function selecionarArquivo(id, selecionado) {
    if (enviando.value || carregando.value) return

    const selecao = new Set(arquivosSelecionados.value)

    if (selecionado) {
      selecao.add(String(id))
    } else {
      selecao.delete(String(id))
    }

    arquivosSelecionados.value = selecao
  }

  function selecionarVisiveis(selecionado) {
    if (enviando.value || carregando.value) return

    const selecao = new Set(arquivosSelecionados.value)

    for (const arquivo of arquivosFiltrados.value) {
      if (selecionado) {
        selecao.add(arquivo.id)
      } else {
        selecao.delete(arquivo.id)
      }
    }

    arquivosSelecionados.value = selecao
  }

  async function enviarArquivos(ids) {
    if (destruido || enviando.value) return

    const selecionados = [...new Set(ids.map(String))]

    if (!selecionados.length) {
      notificar('aviso', 'Selecione pelo menos um arquivo.')
      return
    }

    enviando.value = true

    const sucessos = []
    const falhas = []

    try {
      // Um por vez de proposito: um conjunto so admite uma rodada aberta
      // por vez, entao em paralelo o segundo arquivo do mesmo conjunto
      // levaria 409 do proprio sistema.
      for (const id of selecionados) {
        if (destruido) break

        try {
          const entrega = await processamentoService.encaminhar(id)

          if (destruido) return

          ultimaEntrega.value = { ...entrega, id: String(entrega.arquivoId) }
          sucessos.push(id)
        } catch (erro) {
          if (destruido) return

          const arquivo = arquivos.value.find((item) => item.id === id)

          falhas.push(`${arquivo?.nome ?? id}: ${erro.message}`)
        }
      }

      if (destruido) return

      arquivosSelecionados.value = new Set(
        [...arquivosSelecionados.value].filter((id) => !sucessos.includes(id)),
      )

      if (falhas.length) {
        notificar(
          'erro',
          `${sucessos.length} envio(s) confirmado(s) e ${falhas.length} sem confirmação. ` +
          falhas.join(' '),
        )
      } else {
        notificar(
          'sucesso',
          `${sucessos.length} arquivo(s) com execução retornada. Consulte a situação de cada rodada.`,
        )
      }
    } finally {
      if (!destruido) enviando.value = false
    }

    // Recarrega depois do finally: carregarArquivos retorna cedo se enviando ainda for true.
    if (!destruido) {
      await carregarArquivos()
    }
  }

  function processarArquivosSelecionados() {
    return enviarArquivos([...arquivosSelecionados.value])
  }

  function processarArquivoAtivo() {
    if (!arquivoAtivo.value) return

    return enviarArquivos([arquivoAtivo.value.id])
  }

  async function baixarOriginal() {
    const arquivo = arquivoAtivo.value

    if (!arquivo || baixando.value || destruido) return

    baixando.value = true

    try {
      const conteudo = await processamentoService.baixar(arquivo.id)

      if (destruido) return

      const url = URL.createObjectURL(conteudo)
      const link = document.createElement('a')

      try {
        link.href = url
        link.download = arquivo.nome
        document.body.appendChild(link)
        link.click()
      } finally {
        link.remove()
        setTimeout(() => URL.revokeObjectURL(url), 1000)
      }
    } catch (erro) {
      if (!destruido) notificar('erro', erro.message)
    } finally {
      if (!destruido) baixando.value = false
    }
  }

  function destruir() {
    destruido = true

    consultaLista?.abort()
    consultaDetalhe?.abort()

    clearTimeout(temporizadorNotificacao)
  }

  return {
    arquivos,
    busca,
    fonte,
    status,
    fontes,
    situacoes,
    arquivosFiltrados,
    arquivoAtivo,
    arquivoAtivoId,
    arquivosSelecionados,
    todosVisiveisSelecionados,
    algunsVisiveisSelecionados,
    quantidadeArquivosSelecionados,
    carregando,
    carregandoDetalhe,
    falhouLista,
    falhouDetalhe,
    enviando,
    baixando,
    ultimaEntrega,
    notificacao,
    carregarArquivos,
    abrirArquivo,
    selecionarArquivo,
    selecionarVisiveis,
    processarArquivosSelecionados,
    processarArquivoAtivo,
    baixarOriginal,
    fecharNotificacao,
    destruir,
  }
}

export function processarArquivo(arquivoId) {
  return processamentoService.encaminhar(arquivoId)
}