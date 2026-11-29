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
  criarFormularioFonte,
  validarFonte,
  esferasFonte,
} from '../services/fonteService'

const props = defineProps({
  fonte: { type: Object, default: null },
  fontes: { type: Array, default: () => [] },
  salvando: { type: Boolean, default: false },
})

const emit = defineEmits(['fechar', 'salvar', 'erro'])

const nomeInput = ref(null)
const formularioElement = ref(null)
const tentouSalvar = ref(false)
const tocados = ref({})
const formulario = ref(criarFormularioFonte())

const editando = computed(() => props.fonte?.id != null)
const esferas = esferasFonte

let elementoAnterior
let overflowAnterior

watch(
  () => props.fonte,
  (fonte) => {
    formulario.value = criarFormularioFonte(fonte)
    tentouSalvar.value = false
    tocados.value = {}
  },
  { immediate: true },
)

const erros = computed(() =>
  validarFonte(formulario.value, props.fontes, props.fonte?.id),
)

const errosVisiveis = computed(() =>
  Object.entries(erros.value).filter(
    ([campo]) => tentouSalvar.value || tocados.value[campo],
  ),
)

function erroDe(campo) {
  return (tentouSalvar.value || tocados.value[campo])
    ? erros.value[campo]
    : undefined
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
  nomeInput.value?.focus()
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
        class="cadastros-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="titulo-formulario-fonte"
        aria-describedby="descricao-formulario-fonte"
        :aria-busy="salvando"
        tabindex="-1"
        @keydown="tratarTeclado"
      >
        <header class="cadastros-modal-cabecalho">
          <div>
            <h2 id="titulo-formulario-fonte">
              {{ editando ? 'Editar fonte' : 'Nova fonte' }}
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
              id="descricao-formulario-fonte"
              class="fonte-formulario-descricao"
            >
              Quem produz o dado: o órgão ou a entidade de origem.
              Os conjuntos que ela fornece são cadastrados na outra aba.
            </p>

            <fieldset class="fonte-formulario-campos" :disabled="salvando">
              <div class="cadastros-campo">
                <label for="fonte-nome">Nome da fonte</label>

                <input
                  id="fonte-nome"
                  ref="nomeInput"
                  v-model="formulario.nome"
                  type="text"
                  required
                  maxlength="120"
                  :class="{ 'fonte-campo--invalido': erroDe('nome') }"
                  :aria-invalid="Boolean(erroDe('nome'))"
                  aria-describedby="erro-fonte-nome"
                  placeholder="Instituto Brasileiro do Meio Ambiente"
                  @blur="tocados.nome = true"
                />

                <p v-if="erroDe('nome')" id="erro-fonte-nome" class="fonte-erro-campo">
                  {{ erroDe('nome') }}
                </p>
              </div>

              <div class="cadastros-duas-colunas">
                <div class="cadastros-campo">
                  <label for="fonte-sigla">Sigla</label>

                  <input
                    id="fonte-sigla"
                    v-model="formulario.sigla"
                    type="text"
                    required
                    maxlength="20"
                    :class="{ 'fonte-campo--invalido': erroDe('sigla') }"
                    :aria-invalid="Boolean(erroDe('sigla'))"
                    aria-describedby="erro-fonte-sigla"
                    placeholder="IBAMA"
                    @blur="tocados.sigla = true"
                  />

                  <p v-if="erroDe('sigla')" id="erro-fonte-sigla" class="fonte-erro-campo">
                    {{ erroDe('sigla') }}
                  </p>
                </div>

                <div class="cadastros-campo">
                  <label for="fonte-esfera">Esfera</label>

                  <select
                    id="fonte-esfera"
                    v-model="formulario.esfera"
                    :class="{ 'fonte-campo--invalido': erroDe('esfera') }"
                    :aria-invalid="Boolean(erroDe('esfera'))"
                    aria-describedby="erro-fonte-esfera"
                    @blur="tocados.esfera = true"
                  >
                    <option value="">Selecione</option>

                    <option
                      v-for="esfera in esferas"
                      :key="esfera.valor"
                      :value="esfera.valor"
                    >
                      {{ esfera.nome }}
                    </option>
                  </select>

                  <p v-if="erroDe('esfera')" id="erro-fonte-esfera" class="fonte-erro-campo">
                    {{ erroDe('esfera') }}
                  </p>
                </div>
              </div>

              <div class="cadastros-campo">
                <label for="fonte-url">
                  Endereço oficial <span>(opcional)</span>
                </label>

                <input
                  id="fonte-url"
                  v-model="formulario.url"
                  type="url"
                  maxlength="500"
                  :class="{ 'fonte-campo--invalido': erroDe('url') }"
                  :aria-invalid="Boolean(erroDe('url'))"
                  aria-describedby="ajuda-fonte-url erro-fonte-url"
                  placeholder="https://dadosabertos.ibama.gov.br"
                  @blur="tocados.url = true"
                />

                <p id="ajuda-fonte-url" class="cadastros-ajuda">
                  Onde o órgão publica o dado. Quem for atrás da próxima
                  atualização começa por aqui.
                </p>

                <p v-if="erroDe('url')" id="erro-fonte-url" class="fonte-erro-campo">
                  {{ erroDe('url') }}
                </p>
              </div>
            </fieldset>

            <p
              v-if="tentouSalvar && errosVisiveis.length"
              class="fonte-validacao-resumo"
              role="alert"
            >
              {{ errosVisiveis.length === 1
                ? 'Um campo precisa de atenção antes de salvar.'
                : `${errosVisiveis.length} campos precisam de atenção antes de salvar.` }}
            </p>

            <p v-if="salvando" class="cadastros-ajuda" role="status">
              {{ editando ? 'Salvando alterações...' : 'Salvando fonte...' }}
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
                : editando ? 'Salvar alterações' : 'Salvar fonte' }}
            </button>
          </footer>
        </form>
      </section>
    </div>
  </Teleport>
</template>

<style scoped src="../assets/css/cadastros.css"></style>
<style scoped src="../assets/css/formulario-fonte.css"></style>
