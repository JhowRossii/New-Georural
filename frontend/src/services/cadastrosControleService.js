import { ref } from 'vue'

import { fonteService } from './fonteService'
import { conjuntoService, situacaoDe } from './conjuntoService'
import { tipoConjuntoService } from './tipoConjuntoService'
import { mensagemDeErro } from './erroApiService'

export function criarControleCadastros() {
  const fontes = ref([])
  const conjuntos = ref([])
  const tipos = ref([])

  const carregando = ref(false)
  const carregandoConjuntos = ref(false)

  const erro = ref('')
  const erroConjuntos = ref('')

  const salvandoFonte = ref(false)
  const salvandoConjunto = ref(false)

  const alterandoSituacao = ref(false)

  const feedback = ref(null)

  const leituras = { fontes: null, conjuntos: null, tipos: null }
  let destruido = false
  let sequencia = 0

  function notificar(mensagem, tipo = 'sucesso') {
    feedback.value = { id: ++sequencia, mensagem, tipo }
  }

  function substituir(lista, item) {
    const indice = lista.value.findIndex(
      (atual) => String(atual.id) === String(item.id),
    )

    if (indice === -1) lista.value.push(item)
    else lista.value.splice(indice, 1, item)
  }

  async function ler(chave, service, lista, ocupado, falha) {
    if (destruido) return

    leituras[chave]?.abort()

    const controle = new AbortController()
    leituras[chave] = controle

    if (ocupado) ocupado.value = true
    if (falha) falha.value = ''

    try {
      const dados = await service.listar({ signal: controle.signal })

      if (!destruido && !controle.signal.aborted) lista.value = dados
    } catch (problema) {
      if (destruido || controle.signal.aborted) return

      const mensagem = mensagemDeErro(problema)

      if (falha) falha.value = mensagem
      notificar(mensagem, 'erro')
    } finally {
      if (!destruido && leituras[chave] === controle && ocupado) {
        ocupado.value = false
      }
    }
  }

  function carregarFontes() {
    return ler('fontes', fonteService, fontes, carregando, erro)
  }

  function carregarConjuntos() {
    return ler(
      'conjuntos',
      conjuntoService,
      conjuntos,
      carregandoConjuntos,
      erroConjuntos,
    )
  }

  // Sem os tipos nao da para cadastrar conjunto nenhum, entao a falha
  // aqui aparece no mesmo lugar da falha de conjuntos.
  function carregarTipos() {
    return ler('tipos', tipoConjuntoService, tipos, null, erroConjuntos)
  }

  function ocupado() {
    return (
      salvandoFonte.value ||
      salvandoConjunto.value ||
      alterandoSituacao.value
    )
  }

  async function executar(bandeira, acao, aoConcluir) {
    if (destruido || ocupado()) return false

    bandeira.value = true

    try {
      const registro = await acao()

      if (destruido) return false

      aoConcluir(registro)
      return true
    } catch (problema) {
      if (!destruido) notificar(mensagemDeErro(problema), 'erro')
      return false
    } finally {
      bandeira.value = false
    }
  }

  function salvarFonte(dados) {
    return executar(
      salvandoFonte,
      () => fonteService.salvar(dados, fontes.value),
      (registro) => {
        substituir(fontes, registro)
        notificar(
          dados.id == null
            ? `Fonte ${registro.sigla} cadastrada.`
            : `Fonte ${registro.sigla} atualizada.`,
        )
      },
    )
  }

  function salvarConjunto(dados) {
    return executar(
      salvandoConjunto,
      () =>
        conjuntoService.salvar(
          dados,
          fontes.value,
          tipos.value,
          conjuntos.value,
        ),
      (registro) => {
        substituir(conjuntos, registro)
        notificar(
          dados.id == null
            ? `Conjunto "${registro.nome}" cadastrado.`
            : `Conjunto "${registro.nome}" atualizado.`,
        )
      },
    )
  }

  function alterarSituacaoFonte(fonte) {
    return executar(
      alterandoSituacao,
      () => fonteService.alterarSituacao(fonte),
      (registro) => {
        substituir(fontes, registro)
        notificar(
          registro.ativa
            ? `Fonte ${registro.sigla} reativada.`
            : `Fonte ${registro.sigla} desativada.`,
        )
      },
    )
  }

  function alterarSituacaoConjunto(conjunto, situacao) {
    return executar(
      alterandoSituacao,
      () => conjuntoService.alterarSituacao(conjunto, situacao),
      (registro) => {
        substituir(conjuntos, registro)
        notificar(
          `Conjunto "${registro.nome}" agora está ` +
          `${situacaoDe(registro.situacao).nome.toLowerCase()}.`,
        )
      },
    )
  }

  function destruir() {
    destruido = true
    Object.values(leituras).forEach((controle) => controle?.abort())
  }

  return {
    fontes,
    conjuntos,
    tipos,
    carregando,
    carregandoConjuntos,
    erro,
    erroConjuntos,
    salvandoFonte,
    salvandoConjunto,
    alterandoSituacao,
    feedback,
    carregarFontes,
    carregarConjuntos,
    carregarTipos,
    salvarFonte,
    salvarConjunto,
    alterarSituacaoFonte,
    alterarSituacaoConjunto,
    destruir,
  }
}
