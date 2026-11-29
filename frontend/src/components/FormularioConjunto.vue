<script setup>
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from 'vue'

import {
  criarFormularioConjunto,
  validarConjunto,
  tiposDisponiveis,
  nomeSugerido,
  aceitaApi,
  periodicidades,
  formasDeEntrada,
  coberturas,
  sistemasReferencia,
  formatosDeApi,
  conjuntoService,
} from '../services/conjuntoService'

import {
  fraseDeFormatos,
  fraseDeIndicadores,
} from '../services/tipoConjuntoService'

import { mensagemDeErro } from '../services/erroApiService'

const props = defineProps({
  conjunto: { type: Object, default: null },
  conjuntos: { type: Array, default: () => [] },
  fontes: { type: Array, default: () => [] },
  tipos: { type: Array, default: () => [] },
  fonteIdInicial: { type: [Number, String], default: '' },
  salvando: { type: Boolean, default: false },
})

const emit = defineEmits(['fechar', 'salvar', 'erro'])

const formularioElement = ref(null)
const primeiroCampo = ref(null)
const tentouSalvar = ref(false)
const tocados = ref({})
const formulario = ref(criarFormularioConjunto())
const teste = ref({ estado: 'ocioso', mensagem: '' })

const editando = computed(() => props.conjunto?.id != null)

let elementoAnterior
let overflowAnterior

watch(
  () => props.conjunto,
  (conjunto) => {
    formulario.value = criarFormularioConjunto(
      conjunto,
      props.fonteIdInicial,
    )
    tentouSalvar.value = false
    tocados.value = {}
    teste.value = { estado: 'ocioso', mensagem: '' }
  },
  { immediate: true },
)

const fontesAtivas = computed(() =>
  props.fontes.filter(
    (fonte) =>
      fonte.ativa || String(fonte.id) === String(formulario.value.fonteId),
  ),
)

const fonteEscolhida = computed(() =>
  props.fontes.find(
    (fonte) => String(fonte.id) === String(formulario.value.fonteId),
  ) ?? null,
)

// Um conjunto e o par fonte + tipo, e o banco nao aceita o mesmo par
// duas vezes. Entao o seletor so oferece o que ainda cabe naquela fonte.
const tiposOferecidos = computed(() =>
  tiposDisponiveis(
    props.tipos,
    props.conjuntos,
    formulario.value.fonteId,
    props.conjunto,
  ),
)

const tipoEscolhido = computed(() =>
  props.tipos.find(
    (tipo) => String(tipo.id) === String(formulario.value.tipoId),
  ) ?? null,
)

const comApi = computed(() => aceitaApi(formulario.value.formaEntrada))

const erros = computed(() =>
  validarConjunto(
    formulario.value,
    props.fontes,
    props.tipos,
    props.conjuntos,
  ),
)

const quantidadeDeErros = computed(
  () =>
    Object.entries(erros.value).filter(
      ([campo]) => tentouSalvar.value || tocados.value[campo],
    ).length,
)

function erroDe(campo) {
  return (tentouSalvar.value || tocados.value[campo])
    ? erros.value[campo]
    : undefined
}

// Trocar o tipo reescreve o nome enquanto ele for sugestao nossa.
// Nome que a pessoa digitou fica como esta.
watch(
  () => [formulario.value.tipoId, formulario.value.fonteId],
  (_atual, anterior) => {
    const sugestaoAnterior = nomeSugerido(
      props.tipos.find((tipo) => String(tipo.id) === String(anterior?.[0])),
      props.fontes.find((fonte) => String(fonte.id) === String(anterior?.[1])),
    )

    const atual = formulario.value.nome.trim()

    if (!atual || atual === sugestaoAnterior) {
      formulario.value.nome = nomeSugerido(
        tipoEscolhido.value,
        fonteEscolhida.value,
      )
    }
  },
)

// Mudar endereco ou forma de entrada invalida o teste anterior: ele
// provou que o endereco de antes respondia, nao o de agora.
watch(
  () => [formulario.value.apiEndpoint, formulario.value.formaEntrada],
  () => {
    teste.value = { estado: 'ocioso', mensagem: '' }
  },
)

async function testarEndereco() {
  if (teste.value.estado === 'testando') return

  if (erros.value.apiEndpoint || erros.value.apiFormato) {
    tocados.value.apiEndpoint = true
    tocados.value.apiFormato = true
    return
  }

  teste.value = { estado: 'testando', mensagem: 'Consultando o endereço...' }

  try {
    const retorno = await conjuntoService.testarApi({
      endpoint: formulario.value.apiEndpoint,
      formato: formulario.value.apiFormato,
    })

    teste.value = {
      estado: retorno?.respondeu ? 'ok' : 'falhou',
      mensagem: retorno?.mensagem ?? 'O endereço respondeu.',
    }
  } catch (erro) {
    teste.value = { estado: 'falhou', mensagem: mensagemDeErro(erro) }
  }
}

function fechar() {
  if (!props.salvando) emit('fechar')
}

async function salvar() {
  if (props.salvando) return

  tentouSalvar.value = true

  if (Object.keys(erros.value).length) {
    emit('erro', [...new Set(Object.values(erros.value))].join(' '))

    await nextTick()

    formularioElement.value
      ?.querySelector('[aria-invalid="true"]:not(:disabled)')
      ?.focus()

    return
  }

  emit('salvar', { ...formulario.value })
}

function tratarTeclado(evento) {
  if (evento.key === 'Escape') {
    evento.preventDefault()
    fechar()
    return
  }

  if (evento.key !== 'Tab') return

  const elementos = Array.from(
    evento.currentTarget.querySelectorAll(
      'button:not([disabled]), input:not([disabled]), ' +
      'select:not([disabled]), textarea:not([disabled]), [tabindex="0"]',
    ),
  ).filter(
    (elemento) =>
      !elemento.matches(':disabled') && elemento.getClientRects().length,
  )

  const primeiro = elementos[0]
  const ultimo = elementos[elementos.length - 1]

  if (!primeiro) {
    evento.preventDefault()
    evento.currentTarget.focus()
    return
  }

  if (
    evento.shiftKey &&
    (document.activeElement === primeiro ||
      document.activeElement === evento.currentTarget)
  ) {
    evento.preventDefault()
    ultimo.focus()
  } else if (!evento.shiftKey && document.activeElement === ultimo) {
    evento.preventDefault()
    primeiro.focus()
  }
}

onMounted(async () => {
  elementoAnterior = document.activeElement
  overflowAnterior = document.body.style.overflow
  document.body.style.overflow = 'hidden'

  await nextTick()
  primeiroCampo.value?.focus()
})

onBeforeUnmount(() => {
  document.body.style.overflow = overflowAnterior
  elementoAnterior?.focus()
})
</script>

<template>
  <Teleport to="body">
    <div class="cadastros-overlay" @click.self="fechar">
      <section
        class="cadastros-modal cadastros-modal--amplo"
        role="dialog"
        aria-modal="true"
        aria-labelledby="titulo-formulario-conjunto"
        aria-describedby="descricao-formulario-conjunto"
        :aria-busy="salvando"
        tabindex="-1"
        @keydown="tratarTeclado"
      >
        <header class="cadastros-modal-cabecalho">
          <div>
            <h2 id="titulo-formulario-conjunto">
              {{ editando ? 'Editar conjunto' : 'Novo conjunto de dados' }}
            </h2>
          </div>

          <button
            type="button"
            class="cadastros-fechar"
            aria-label="Fechar formulário"
            :disabled="salvando"
            @click="fechar"
          >
            <svg
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              aria-hidden="true"
            >
              <path d="m6 6 12 12M18 6 6 18" />
            </svg>
          </button>
        </header>

        <form
          ref="formularioElement"
          novalidate
          v-autorizado="'operar'"
          @submit.prevent="salvar"
        >
          <div class="cadastros-modal-conteudo">
            <p
              id="descricao-formulario-conjunto"
              class="conjunto-formulario-descricao"
            >
              Uma camada de dados vinda de uma fonte. É o que se ingere,
              se versiona e se publica.
            </p>

            <fieldset class="conjunto-formulario-campos" :disabled="salvando">
              <div class="cadastros-duas-colunas">
                <div class="cadastros-campo">
                  <label for="conjunto-fonte">Fonte</label>

                  <select
                    id="conjunto-fonte"
                    ref="primeiroCampo"
                    v-model="formulario.fonteId"
                    :disabled="editando"
                    :class="{ 'conjunto-campo--invalido': erroDe('fonteId') }"
                    :aria-invalid="Boolean(erroDe('fonteId'))"
                    aria-describedby="ajuda-conjunto-fonte erro-conjunto-fonte"
                    @blur="tocados.fonteId = true"
                  >
                    <option value="">Selecione</option>

                    <option
                      v-for="fonte in fontesAtivas"
                      :key="fonte.id"
                      :value="fonte.id"
                    >
                      {{ fonte.sigla }} — {{ fonte.nome }}
                    </option>
                  </select>

                  <p v-if="editando" id="ajuda-conjunto-fonte" class="cadastros-ajuda">
                    A fonte não muda depois de criado. Para outra fonte,
                    cadastre outro conjunto.
                  </p>

                  <p
                    v-if="erroDe('fonteId')"
                    id="erro-conjunto-fonte"
                    class="conjunto-erro-campo"
                  >
                    {{ erroDe('fonteId') }}
                  </p>
                </div>

                <div class="cadastros-campo">
                  <label for="conjunto-tipo">Tipo de camada</label>

                  <select
                    id="conjunto-tipo"
                    v-model="formulario.tipoId"
                    :disabled="editando || !formulario.fonteId"
                    :class="{ 'conjunto-campo--invalido': erroDe('tipoId') }"
                    :aria-invalid="Boolean(erroDe('tipoId'))"
                    aria-describedby="ajuda-conjunto-tipo erro-conjunto-tipo"
                    @blur="tocados.tipoId = true"
                  >
                    <option value="">
                      {{ formulario.fonteId ? 'Selecione' : 'Escolha a fonte primeiro' }}
                    </option>

                    <option
                      v-for="tipo in tiposOferecidos"
                      :key="tipo.id"
                      :value="tipo.id"
                    >
                      {{ tipo.nome }}
                    </option>
                  </select>

                  <p
                    v-if="tipoEscolhido"
                    id="ajuda-conjunto-tipo"
                    class="conjunto-tipo-ajuda"
                  >
                    {{ fraseDeFormatos(tipoEscolhido) }}
                    {{ fraseDeIndicadores(tipoEscolhido) }}
                  </p>

                  <p
                    v-else-if="formulario.fonteId && !tiposOferecidos.length"
                    id="ajuda-conjunto-tipo"
                    class="cadastros-ajuda"
                  >
                    Essa fonte já tem conjunto cadastrado para todos os tipos.
                  </p>

                  <p
                    v-if="erroDe('tipoId')"
                    id="erro-conjunto-tipo"
                    class="conjunto-erro-campo"
                  >
                    {{ erroDe('tipoId') }}
                  </p>
                </div>
              </div>

              <div class="cadastros-campo">
                <label for="conjunto-nome">Nome do conjunto</label>

                <input
                  id="conjunto-nome"
                  v-model="formulario.nome"
                  type="text"
                  required
                  maxlength="160"
                  :class="{ 'conjunto-campo--invalido': erroDe('nome') }"
                  :aria-invalid="Boolean(erroDe('nome'))"
                  aria-describedby="erro-conjunto-nome"
                  placeholder="Embargos ambientais — IBAMA"
                  @blur="tocados.nome = true"
                />

                <p v-if="erroDe('nome')" id="erro-conjunto-nome" class="conjunto-erro-campo">
                  {{ erroDe('nome') }}
                </p>
              </div>

              <div class="cadastros-campo">
                <label for="conjunto-descricao">
                  Descrição <span>(opcional)</span>
                </label>

                <textarea
                  id="conjunto-descricao"
                  v-model="formulario.descricao"
                  rows="2"
                  maxlength="400"
                  :class="{ 'conjunto-campo--invalido': erroDe('descricao') }"
                  :aria-invalid="Boolean(erroDe('descricao'))"
                  placeholder="O que este conjunto contém e para que serve."
                  @blur="tocados.descricao = true"
                ></textarea>

                <p v-if="erroDe('descricao')" class="conjunto-erro-campo">
                  {{ erroDe('descricao') }}
                </p>
              </div>

              <div class="cadastros-duas-colunas">
                <div class="cadastros-campo">
                  <label for="conjunto-srs">Sistema de referência</label>

                  <select
                    id="conjunto-srs"
                    v-model.number="formulario.srs"
                    :class="{ 'conjunto-campo--invalido': erroDe('srs') }"
                    :aria-invalid="Boolean(erroDe('srs'))"
                    @blur="tocados.srs = true"
                  >
                    <option
                      v-for="sistema in sistemasReferencia"
                      :key="sistema.valor"
                      :value="sistema.valor"
                    >
                      {{ sistema.nome }}
                    </option>
                  </select>

                  <p v-if="erroDe('srs')" class="conjunto-erro-campo">
                    {{ erroDe('srs') }}
                  </p>
                </div>

                <div class="cadastros-campo">
                  <label for="conjunto-cobertura">Abrangência</label>

                  <select
                    id="conjunto-cobertura"
                    v-model="formulario.cobertura"
                    :class="{ 'conjunto-campo--invalido': erroDe('cobertura') }"
                    :aria-invalid="Boolean(erroDe('cobertura'))"
                    @blur="tocados.cobertura = true"
                  >
                    <option
                      v-for="item in coberturas"
                      :key="item.valor"
                      :value="item.valor"
                    >
                      {{ item.nome }}
                    </option>
                  </select>

                  <p v-if="erroDe('cobertura')" class="conjunto-erro-campo">
                    {{ erroDe('cobertura') }}
                  </p>
                </div>
              </div>
            </fieldset>

            <fieldset class="conjunto-formulario-campos" :disabled="salvando">
              <legend class="conjunto-legenda">Entrada de dados</legend>

              <div class="cadastros-campo">
                <span class="cadastros-label">Como o dado chega</span>

                <div
                  class="conjunto-entrada-opcoes"
                  role="radiogroup"
                  aria-label="Como o dado chega"
                >
                  <label
                    v-for="forma in formasDeEntrada"
                    :key="forma.valor"
                    class="conjunto-entrada-opcao"
                    :class="{
                      'conjunto-entrada-opcao--ativa':
                        formulario.formaEntrada === forma.valor,
                    }"
                  >
                    <input
                      v-model="formulario.formaEntrada"
                      type="radio"
                      name="forma-entrada"
                      :value="forma.valor"
                    />

                    <span>{{ forma.nome }}</span>
                    <small>{{ forma.ajuda }}</small>
                  </label>
                </div>
              </div>

              <template v-if="comApi">
                <div class="cadastros-campo">
                  <label for="conjunto-endpoint">Endereço da API</label>

                  <div class="conjunto-teste">
                    <input
                      id="conjunto-endpoint"
                      v-model="formulario.apiEndpoint"
                      type="url"
                      maxlength="500"
                      :class="{
                        'conjunto-campo--invalido': erroDe('apiEndpoint'),
                      }"
                      :aria-invalid="Boolean(erroDe('apiEndpoint'))"
                      aria-describedby="erro-conjunto-endpoint"
                      placeholder="https://dadosabertos.ibama.gov.br/embargos"
                      @blur="tocados.apiEndpoint = true"
                    />

                    <button
                      type="button"
                      class="cadastros-botao"
                      :disabled="teste.estado === 'testando'"
                      @click="testarEndereco"
                    >
                      {{ teste.estado === 'testando' ? 'Testando...' : 'Testar' }}
                    </button>
                  </div>

                  <p
                    v-if="erroDe('apiEndpoint')"
                    id="erro-conjunto-endpoint"
                    class="conjunto-erro-campo"
                  >
                    {{ erroDe('apiEndpoint') }}
                  </p>

                  <p
                    v-if="teste.estado !== 'ocioso'"
                    class="conjunto-teste-resultado"
                    :class="`conjunto-teste-resultado--${teste.estado}`"
                    role="status"
                  >
                    {{ teste.mensagem }}
                  </p>
                </div>

                <div class="cadastros-campo">
                  <label for="conjunto-formato">Formato da resposta</label>

                  <select
                    id="conjunto-formato"
                    v-model="formulario.apiFormato"
                    :class="{ 'conjunto-campo--invalido': erroDe('apiFormato') }"
                    :aria-invalid="Boolean(erroDe('apiFormato'))"
                    @blur="tocados.apiFormato = true"
                  >
                    <option
                      v-for="formato in formatosDeApi"
                      :key="formato.valor"
                      :value="formato.valor"
                    >
                      {{ formato.nome }}
                    </option>
                  </select>

                  <p v-if="erroDe('apiFormato')" class="conjunto-erro-campo">
                    {{ erroDe('apiFormato') }}
                  </p>
                </div>
              </template>

              <div class="cadastros-campo">
                <label for="conjunto-periodicidade">
                  Com que frequência a fonte atualiza
                </label>

                <select
                  id="conjunto-periodicidade"
                  v-model="formulario.periodicidade"
                  :class="{
                    'conjunto-campo--invalido': erroDe('periodicidade'),
                  }"
                  :aria-invalid="Boolean(erroDe('periodicidade'))"
                  aria-describedby="ajuda-conjunto-periodicidade"
                  @blur="tocados.periodicidade = true"
                >
                  <option
                    v-for="item in periodicidades"
                    :key="item.valor"
                    :value="item.valor"
                  >
                    {{ item.nome }}
                  </option>
                </select>

                <p
                  v-if="comApi"
                  id="ajuda-conjunto-periodicidade"
                  class="conjunto-nota"
                >
                  É isto que decide de quanto em quanto tempo a varredura
                  procura dado novo neste endereço.
                </p>

                <p v-if="erroDe('periodicidade')" class="conjunto-erro-campo">
                  {{ erroDe('periodicidade') }}
                </p>
              </div>
            </fieldset>

            <p
              v-if="tentouSalvar && quantidadeDeErros"
              class="conjunto-validacao-resumo"
              role="alert"
            >
              {{ quantidadeDeErros === 1
                ? 'Um campo precisa de atenção antes de salvar.'
                : `${quantidadeDeErros} campos precisam de atenção antes de salvar.` }}
            </p>

            <p v-if="salvando" class="cadastros-ajuda" role="status">
              {{ editando ? 'Salvando alterações...' : 'Salvando conjunto...' }}
            </p>
          </div>

          <footer class="cadastros-modal-rodape">
            <button
              type="button"
              class="cadastros-botao"
              :disabled="salvando"
              @click="fechar"
            >
              Cancelar
            </button>

            <button
              type="submit"
              class="cadastros-botao cadastros-botao--principal"
              :disabled="salvando"
            >
              {{ salvando
                ? 'Salvando...'
                : editando ? 'Salvar alterações' : 'Salvar conjunto' }}
            </button>
          </footer>
        </form>
      </section>
    </div>
  </Teleport>
</template>

<style scoped src="../assets/css/cadastros.css"></style>
<style scoped src="../assets/css/formulario-conjunto.css"></style>
