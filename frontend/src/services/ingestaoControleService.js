import { computed, ref } from 'vue'

import { fonteService } from './fonteService'
import { conjuntoService } from './conjuntoService'

import {
  ingestaoService,
  mensagemErroIngestao,
  consultaIngestaoCancelada,
} from './ingestaoService'

export function criarControleIngestao() {
  const fontes = ref([])
  const conjuntos = ref([])

  const carregandoListas = ref(false)
  const enviando = ref(false)
  const falhou = ref(false)

  const mensagem = ref('')
  const tipoMensagem = ref('erro')

  const configuracao = ref(null)
  const resultado = ref(null)
  const consultaApi = ref(null)
  const itensSelecionados = ref([])
  const chaveFormulario = ref(0)

  let consulta = null
  let destruido = false

  const carregando = computed(() =>
    carregandoListas.value || enviando.value,
  )

  const fonteConfigurada = computed(() =>
    fontes.value.find(item =>
      String(item.id) === String(configuracao.value?.fonteId),
    ) ?? null,
  )

  const conjuntoConfigurado = computed(() =>
    conjuntos.value.find(item =>
      String(item.id) === String(configuracao.value?.conjuntoId),
    ) ?? null,
  )

  function notificar(tipo, texto) {
    if (destruido) return

    tipoMensagem.value = tipo
    mensagem.value = texto
  }

  function exibirErro(erro) {
    if (destruido || consultaIngestaoCancelada(erro)) return

    notificar('erro', mensagemErroIngestao(erro))
  }

  function receberConsultaApi(dados) {
    if (destruido) return

    consultaApi.value = dados
    itensSelecionados.value = []
  }

  function receberSelecaoApi(itens) {
    if (destruido) return

    itensSelecionados.value =
      Array.isArray(itens) ? [...itens] : []
  }

  function limparResultado() {
    if (enviando.value) return

    configuracao.value = null
    resultado.value = null
    consultaApi.value = null
    itensSelecionados.value = []
  }

  async function carregar() {
    if (destruido || enviando.value) return

    consulta?.abort()

    const atual = new AbortController()
    consulta = atual

    carregandoListas.value = true
    falhou.value = false
    mensagem.value = ''

    fontes.value = []
    conjuntos.value = []

    limparResultado()

    try {
      const [listaFontes, listaConjuntos] = await Promise.all([
        fonteService.listar({ signal: atual.signal }),
        conjuntoService.listar({ signal: atual.signal }),
      ])

      if (
        destruido ||
        atual.signal.aborted ||
        consulta !== atual
      ) {
        return
      }

      fontes.value = listaFontes
      conjuntos.value = listaConjuntos
    } catch (erro) {
      if (
        destruido ||
        atual.signal.aborted ||
        consulta !== atual ||
        consultaIngestaoCancelada(erro)
      ) {
        return
      }

      atual.abort()
      falhou.value = true
      exibirErro(erro)
    } finally {
      if (!destruido && consulta === atual) {
        carregandoListas.value = false
        consulta = null
      }
    }
  }

  async function receberConfiguracao(dados) {
    if (destruido || carregando.value) return

    mensagem.value = ''
    resultado.value = null
    configuracao.value = null

    try {
      const fonte = fontes.value.find(item =>
        item.ativa &&
        String(item.id) === String(dados?.fonteId),
      )

      const conjunto = conjuntos.value.find(item =>
        item.situacao === 'ATIVO' &&
        String(item.id) === String(dados?.conjuntoId) &&
        String(item.fonteId) === String(fonte?.id),
      )

      if (!fonte || !conjunto) {
        throw new Error(
          'Selecione uma fonte e um conjunto ativos.',
        )
      }

      if (dados.metodo !== 'upload' || !['UPLOAD', 'AMBOS'].includes(conjunto.formaEntrada)) {
        throw new Error('O conjunto não permite upload manual.')
      }
      const arquivos = Array.from(dados.arquivos || []).filter(Boolean)
      if (!arquivos.length) throw new Error('Selecione pelo menos um arquivo.')
      enviando.value = true
      const resposta = await ingestaoService.enviarUpload(conjunto.id, arquivos, dados.competencia)

      if (destruido) return

      configuracao.value = {
        ...dados,
        arquivos: dados.metodo === 'upload' ? arquivos : [],
      }

      resultado.value = resposta

      const aceitos = resposta.filter(a => a.aceito).length
      const duplicados = resposta.filter(a => a.situacao === 'DUPLICADO').length
      const recusados = resposta.length - aceitos - duplicados
      notificar(recusados ? 'aviso' : 'sucesso',
        `${aceitos} recebido(s), ${duplicados} duplicado(s) e ${recusados} recusado(s).`)

      consultaApi.value = null
      itensSelecionados.value = []
      chaveFormulario.value++
    } catch (erro) {
      if (!destruido && !consultaIngestaoCancelada(erro)) {
        notificar(
          'erro',
          mensagemErroIngestao(erro, enviando.value),
        )
      }
    } finally {
      if (!destruido) enviando.value = false
    }
  }

  function fecharMensagem() {
    mensagem.value = ''
  }

  function destruir() {
    destruido = true
    consulta?.abort()
  }

  return {
    fontes,
    conjuntos,
    carregando,
    enviando,
    falhou,
    mensagem,
    tipoMensagem,
    configuracao,
    resultado,
    fonteConfigurada,
    conjuntoConfigurado,
    consultaApi,
    itensSelecionados,
    chaveFormulario,
    carregar,
    receberConfiguracao,
    receberConsultaApi,
    receberSelecaoApi,
    limparResultado,
    exibirErro,
    fecharMensagem,
    destruir,
  }
}
