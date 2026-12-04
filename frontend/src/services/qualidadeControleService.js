import { computed, ref } from 'vue'
import {
  publicacaoService,
  requisicaoPublicacaoCancelada,
} from './publicacaoService'
import { criarFeedbackPublicacao } from './publicacaoErroService'
import qualidadeIndicadoresService, {
  requisicaoIndicadoresCancelada,
} from './qualidadeIndicadoresService'

// US#15. Duas correcoes em relacao a versao anterior:
//
// 1. "Devolver para correcao" saiu. Nao existe rota de reprovacao na
//    API nova e nao deve existir: publicacao e imutavel, e devolver
//    sugeria um caminho de volta que o sistema nao tem.
// 2. Versao em RASCUNHO nao e mais rotulada "Aprovada". Ela esta
//    esperando decisao -- dizer que ja foi aprovada e o contrario do
//    que a tela existe para fazer.

export function formatarNumero(valor) {
  return Number(valor ?? 0).toLocaleString('pt-BR')
}

export function formatarData(valor) {
  if (!valor) return '—'
  const data = new Date(valor)
  if (Number.isNaN(data.getTime())) return String(valor)

  return data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
}

function normalizarVersaoFila(v) {
  const rejeitadas = Number(v.registrosEmQuarentena ?? v.rejeitadas ?? 0)
  const aprovadas = Number(v.registrosAprovados ?? v.aprovadas ?? v.registros ?? 0)
  const automatica = Boolean(v.automatica ?? v.dagRunId)

  return {
    ...v,
    id: String(v.id),
    numero: v.numero ?? v.id,
    conjunto: v.conjunto ?? v.nomeConjunto ?? v.indicador ?? 'Conjunto principal',
    automatica,
    arquivo: v.arquivo ?? v.nomeArquivo ?? '—',
    geradaEm: v.geradaEm ?? v.criadoEm ?? v.dataCriacao ?? null,
    quem: v.quem ?? v.autor ?? (automatica ? 'Airflow' : 'Operador'),
    aprovadas,
    rejeitadas,
    conclusao: {
      classe: rejeitadas > 0 ? 'aviso' : 'neutro',
      texto: rejeitadas > 0 ? 'Aguardando decisão · com ressalvas' : 'Aguardando decisão',
    },
  }
}

export function criarControleQualidade() {
  const versaoId = ref('')
  const ciente = ref(false)

  const resultado = ref(null)
  const versao = ref(null)
  const detalhe = ref(null)

  const publicando = ref(false)
  const carregandoDetalhe = ref(false)
  const carregandoVersoes = ref(false)

  const erroFila = ref('')
  const erroDetalhe = ref('')

  const versoesPublicadas = ref([])
  const versoes = ref([])

  const feedback = criarFeedbackPublicacao()

  let consultaDetalhe = null
  let consultaVersoes = new AbortController()
  let destruido = false

  const enviando = computed(() => publicando.value)

  const fila = computed(() =>
    versoes.value
      .filter((v) => v.situacao === 'RASCUNHO' || !v.situacao)
      .map(normalizarVersaoFila),
  )

  const versaoSelecionada = computed(() => {
    const id = versaoId.value.trim()
    return fila.value.find((item) => item.id === id) ?? null
  })

  async function escolherVersao(id) {
    consultaDetalhe?.abort()

    versaoId.value = String(id ?? '')
    versao.value = null
    detalhe.value = null
    resultado.value = null
    ciente.value = false
    erroDetalhe.value = ''
    feedback.registrarErro('publicacao', null)

    const item = fila.value.find((v) => v.id === String(id))

    if (!item) {
      carregandoDetalhe.value = false
      return
    }

    const atual = new AbortController()
    consultaDetalhe = atual
    carregandoDetalhe.value = true

    try {
      // As duas leituras sao da mesma versao: a conferencia completa e
      // o relatorio de qualidade. Uma falhando nao derruba a outra.
      const [detalheVersao, qualidade] = await Promise.all([
        qualidadeIndicadoresService.carregarDetalhe(item, { signal: atual.signal }),
        publicacaoService.consultarQualidade(item.id, { signal: atual.signal }).catch(() => null),
      ])

      if (destruido || atual.signal.aborted || consultaDetalhe !== atual) return

      detalhe.value = detalheVersao
      resultado.value = qualidade
    } catch (erro) {
      if (
        destruido ||
        atual.signal.aborted ||
        consultaDetalhe !== atual ||
        requisicaoIndicadoresCancelada(erro)
      ) {
        return
      }

      erroDetalhe.value = erro.message || 'Erro ao carregar os detalhes da versão.'
    } finally {
      if (!destruido && consultaDetalhe === atual) {
        carregandoDetalhe.value = false
        consultaDetalhe = null
      }
    }
  }

  async function carregarVersoes() {
    if (destruido) return

    consultaVersoes.abort()
    consultaVersoes = new AbortController()

    carregandoVersoes.value = true
    erroFila.value = ''
    feedback.registrarErro('versoes', null)

    try {
      const dados = await publicacaoService.listarVersoes({ signal: consultaVersoes.signal })
      if (destruido) return

      versoes.value = dados
      versoesPublicadas.value = dados.filter((item) =>
        ['VIGENTE', 'ANTERIOR'].includes(item.situacao),
      )
    } catch (erro) {
      if (!destruido && !requisicaoPublicacaoCancelada(erro)) {
        erroFila.value = erro.message || 'Erro ao carregar as versões.'
        feedback.registrarErro('versoes', erro)
      }
    } finally {
      if (!destruido) carregandoVersoes.value = false
    }
  }

  async function carregarFila(manterEscolhida = true) {
    await carregarVersoes()
    if (erroFila.value) return

    const existe = fila.value.some((v) => v.id === versaoId.value)
    const proximaId = manterEscolhida && existe ? versaoId.value : (fila.value[0]?.id ?? null)

    if (proximaId !== versaoId.value || !detalhe.value) {
      await escolherVersao(proximaId)
    }
  }

  async function publicar() {
    if (destruido || publicando.value || !versaoSelecionada.value) return

    feedback.registrarErro('publicacao', null)

    try {
      const alvo = versaoSelecionada.value

      if (detalhe.value?.regrasQueFalharam?.some((r) => r.severidade === 'BLOQUEIA')) {
        throw new Error('Não é possível publicar uma versão com regras bloqueantes violadas.')
      }

      const qtdQuarentena = resultado.value?.registrosEmQuarentena ?? alvo.rejeitadas ?? 0

      if (qtdQuarentena > 0 && !ciente.value) {
        throw new Error('Confirme que está ciente das feições em quarentena antes de publicar.')
      }

      publicando.value = true

      const publicada = await publicacaoService.publicar(alvo.id)
      if (destruido) return

      versao.value = publicada
      ciente.value = false

      feedback.notificar(
        'sucesso',
        'Publicação confirmada',
        `A versão #${alvo.numero} passou a ser a vigente.`,
      )

      await carregarFila(false)
    } catch (erro) {
      if (!destruido) {
        feedback.registrarErro('publicacao', erro)
        feedback.notificar('erro', 'Falha na publicação', erro.message)
      }
    } finally {
      if (!destruido) publicando.value = false
    }
  }

  function obterRotaQuarentena() {
    const execId = versaoSelecionada.value?.execucaoId

    if (!execId) {
      feedback.notificar(
        'aviso',
        'Execução não identificada',
        'Não foi possível identificar a execução desta versão.',
      )
      return null
    }

    return { path: '/quarentena', query: { execucaoId: execId } }
  }

  function destruir() {
    destruido = true
    consultaDetalhe?.abort()
    consultaVersoes.abort()
  }

  return {
    fila,
    versaoSelecionada,
    detalhe,
    ciente,
    versoesPublicadas,
    carregandoFila: carregandoVersoes,
    carregandoDetalhe,
    enviando,
    erroFila,
    erroDetalhe,
    notificacoes: feedback.notificacoes,
    fecharNotificacao: feedback.fechar,
    carregarFila,
    escolherVersao,
    publicar,
    obterRotaQuarentena,
    destruir,
    fmt: formatarNumero,
    fmtData: formatarData,
  }
}

export default criarControleQualidade