<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { OPERACOES_AUDITORIA } from '../services/historicoAcoesService'

defineOptions({
  name: 'ModalDetalheAuditoria',
})

const props = defineProps({
  evento: {
    type: Object,
    default: null,
  },
})

const emit = defineEmits(['fechar'])

// Entidade com artigo, para a frase sair em portugues de gente:
// "alterou A versao", "apagou O usuario".
const ENTIDADES = {
  VERSAO: { rotulo: 'versão', artigo: 'a' },
  REGRA_CALCULO: { rotulo: 'regra de cálculo', artigo: 'a' },
  PARAMETRO_REGRA_CALCULO: { rotulo: 'parâmetro da regra de cálculo', artigo: 'o' },
  ARQUIVO_BRUTO: { rotulo: 'arquivo recebido', artigo: 'o' },
  CONJUNTO_DADOS: { rotulo: 'conjunto de dados', artigo: 'o' },
  EXECUCAO_PIPELINE: { rotulo: 'execução do pipeline', artigo: 'a' },
  USUARIO: { rotulo: 'usuário', artigo: 'o' },
  FONTE_DO_DADO: { rotulo: 'fonte de dados', artigo: 'a' },
}

// Operacoes que ja sao o evento inteiro: nao recebem complemento,
// senao vira "Fulano chamou a API a versao".
const EVENTOS = new Set([
  'LOGIN',
  'LOGOUT',
  'DOWNLOAD',
  'EXPORT',
  'API_ACCESS',
  'UPLOAD',
  'EXECUCAO',
  'REENVIO_CONVITE',
  'ACESSO_NEGADO',
])

const CAMPOS = {
  situacao: 'Situação',
  acao: 'Ação',
  nome: 'Nome',
  email: 'E-mail',
  ativo: 'Ativo',
  per_id: 'Perfil',
  perfil: 'Perfil',
  perfilId: 'Perfil',
  competencia: 'Competência',
  hash: 'Hash do arquivo',
  numero: 'Número',
  versao: 'Versão',
  regraId: 'Regra de cálculo',
  conjuntoId: 'Conjunto de dados',
  arquivoBrutoId: 'Arquivo recebido',
  execucaoId: 'Execução',
  chaveObjeto: 'Caminho no datalake',
  tamanhoBytes: 'Tamanho',
  nomeOriginal: 'Nome do arquivo',
  tipoConteudo: 'Formato',
  dataPublicacao: 'Publicação',
  publicadoPor: 'Publicado por',
  motivo: 'Motivo',
  observacao: 'Observação',
}

// Coluna que nao esta no dicionario ainda assim vira texto legivel:
// tira o prefixo da tabela, separa o camelCase, sobe a inicial.
function rotuloCampo(chave) {
  if (CAMPOS[chave]) return CAMPOS[chave]

  const texto = String(chave)
    .replace(/^(per|con|fon|aud|usu|arq|ver|reg|exe|eta|tip|imo|ind|mun|res)_/, '')
    .replace(/[_-]+/g, ' ')
    .replace(/([a-z\d])([A-Z])/g, '$1 $2')
    .trim()

  if (!texto) return String(chave)

  return texto.charAt(0).toLocaleUpperCase('pt-BR') + texto.slice(1)
}

const ISO = /^\d{4}-\d{2}-\d{2}([T ]\d{2}:\d{2})/

function fmtValor(valor) {
  if (valor === undefined) return { texto: 'não existia', fraco: true }
  if (valor === null) return { texto: 'vazio', fraco: true }
  if (typeof valor === 'boolean') return { texto: valor ? 'sim' : 'não' }

  if (typeof valor === 'number') {
    return { texto: valor.toLocaleString('pt-BR') }
  }

  if (typeof valor === 'string') {
    if (!valor.trim()) return { texto: 'vazio', fraco: true }

    if (ISO.test(valor)) {
      const data = new Date(valor)
      if (!Number.isNaN(data.getTime())) {
        return { texto: data.toLocaleString('pt-BR') }
      }
    }

    return { texto: valor }
  }

  return { texto: JSON.stringify(valor, null, 2), mono: true }
}

function fmtPorExtenso(valor) {
  if (!valor) return 'data não registrada'

  const data = valor instanceof Date ? valor : new Date(valor)

  if (Number.isNaN(data.getTime())) return String(valor)

  return data.toLocaleString('pt-BR', {
    weekday: 'long',
    day: '2-digit',
    month: 'long',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  })
}

function fmtRelativo(valor) {
  if (!valor) return ''

  const data = valor instanceof Date ? valor : new Date(valor)

  if (Number.isNaN(data.getTime())) return ''

  const rtf = new Intl.RelativeTimeFormat('pt-BR', { numeric: 'auto' })
  const faixas = [
    ['second', 60],
    ['minute', 60],
    ['hour', 24],
    ['day', 7],
    ['week', 4.35],
    ['month', 12],
    ['year', Number.POSITIVE_INFINITY],
  ]

  let valorNaUnidade = (Date.now() - data.getTime()) / 1000

  for (const [unidade, passo] of faixas) {
    if (Math.abs(valorNaUnidade) < passo) {
      return rtf.format(-Math.round(valorNaUnidade), unidade)
    }
    valorNaUnidade /= passo
  }

  return ''
}

const verbo = computed(() => {
  const operacao = props.evento?.operacao
  if (!operacao) return ''
  return (OPERACOES_AUDITORIA[operacao] || operacao).toLocaleLowerCase('pt-BR')
})

const acao = computed(() => {
  const operacao = props.evento?.operacao
  if (!operacao) return '—'
  return OPERACOES_AUDITORIA[operacao] || operacao
})

const entidadeRotulo = computed(() => {
  const entidade = props.evento?.entidade
  if (!entidade) return '—'
  return ENTIDADES[entidade]?.rotulo ?? rotuloCampo(entidade).toLocaleLowerCase('pt-BR')
})

const alvo = computed(() => {
  const evento = props.evento
  if (!evento) return ''

  const temId = evento.registroId !== null && evento.registroId !== undefined

  if (EVENTOS.has(evento.operacao) && !temId) return ''

  const artigo = ENTIDADES[evento.entidade]?.artigo ?? 'o'
  const sufixo = temId ? ` #${evento.registroId}` : ''

  return `${artigo} ${entidadeRotulo.value}${sufixo}`
})

const quem = computed(() => props.evento?.usuario?.nome || 'Responsável não informado')

const frase = computed(() => {
  if (!props.evento) return ''
  return alvo.value
    ? `${quem.value} ${verbo.value} ${alvo.value}.`
    : `${quem.value} ${verbo.value}.`
})

// Uma linha por campo, com os dois lados e se mudou.
// Campo ausente de um lado nao e a mesma coisa que campo nulo:
// INSERT nao tem "antes", DELETE nao tem "depois".
const linhas = computed(() => {
  const evento = props.evento
  if (!evento) return []

  const chaves = [
    ...new Set([
      ...Object.keys(evento.antigos ?? {}),
      ...Object.keys(evento.novos ?? {}),
    ]),
  ]

  return chaves
    .map((chave) => {
      const antes = evento.antigos ? evento.antigos[chave] : undefined
      const depois = evento.novos ? evento.novos[chave] : undefined

      return {
        chave,
        rotulo: rotuloCampo(chave),
        antes: fmtValor(antes),
        depois: fmtValor(depois),
        mudou: JSON.stringify(antes) !== JSON.stringify(depois),
      }
    })
    .sort((a, b) => {
      if (a.mudou !== b.mudou) return a.mudou ? -1 : 1
      return a.rotulo.localeCompare(b.rotulo, 'pt-BR')
    })
})

const mudadas = computed(() => linhas.value.filter((linha) => linha.mudou))
const verTodos = ref(false)
const linhasVisiveis = computed(() => (verTodos.value ? linhas.value : mudadas.value))

const caixa = ref(null)

let elementoAnterior = null
let overflowAnterior = ''
let modalAtivo = false

function restaurar() {
  if (!modalAtivo) return

  document.body.style.overflow = overflowAnterior
  modalAtivo = false

  if (elementoAnterior?.isConnected) {
    elementoAnterior.focus?.()
  }

  elementoAnterior = null
}

watch(
  () => props.evento,
  async (evento) => {
    verTodos.value = false

    if (!evento) {
      restaurar()
      return
    }

    if (!modalAtivo) {
      elementoAnterior = document.activeElement
      overflowAnterior = document.body.style.overflow
      modalAtivo = true
    }

    document.body.style.overflow = 'hidden'

    await nextTick()

    if (props.evento) {
      caixa.value?.querySelector('button')?.focus()
    }
  },
  { immediate: true },
)

onBeforeUnmount(restaurar)

function tratarTeclado(evento) {
  if (evento.key === 'Escape') {
    evento.preventDefault()
    evento.stopPropagation()
    emit('fechar')
    return
  }

  if (evento.key !== 'Tab' || !caixa.value) return

  const botoes = [...caixa.value.querySelectorAll('button')]
    .filter((botao) => !botao.disabled)

  const primeiro = botoes[0]
  const ultimo = botoes.at(-1)

  if (!primeiro) {
    evento.preventDefault()
    caixa.value.focus()
    return
  }

  if (evento.shiftKey && document.activeElement === primeiro) {
    evento.preventDefault()
    ultimo.focus()
  } else if (!evento.shiftKey && document.activeElement === ultimo) {
    evento.preventDefault()
    primeiro.focus()
  }
}
</script>

<template>
  <div
    v-if="evento"
    class="pg-modal"
    role="dialog"
    aria-modal="true"
    aria-labelledby="auditoria-detalhe-titulo"
    @keydown="tratarTeclado"
    @click.self="emit('fechar')"
  >
    <div
      ref="caixa"
      class="pg-modal-caixa"
      tabindex="-1"
    >
      <header>
        <div>
          <h2 id="auditoria-detalhe-titulo">
            {{ acao }} · {{ entidadeRotulo }}

            <span
              v-if="evento.registroId !== null && evento.registroId !== undefined"
              class="pg-mono aud-titulo-id"
            >
              #{{ evento.registroId }}
            </span>
          </h2>
        </div>

        <button
          type="button"
          class="pg-botao"
          @click="emit('fechar')"
        >
          Fechar
        </button>
      </header>

      <p class="aud-frase">
        <strong>{{ frase }}</strong>
        <span class="aud-frase-quando">
          {{ fmtPorExtenso(evento.quando) }}
          <template v-if="fmtRelativo(evento.quando)">
            · {{ fmtRelativo(evento.quando) }}
          </template>
        </span>
      </p>

      <div class="aud-modal-meta">
        <div>
          <span>Quem</span>
          <strong>
            {{ quem }}
            <span
              v-if="evento.usuario?.automatico"
              class="aud-auto"
            >
              automático
            </span>
          </strong>
        </div>

        <div>
          <span>O que fez</span>
          <strong>{{ acao }}</strong>
        </div>

        <div>
          <span>Sobre o quê</span>
          <strong>
            {{ entidadeRotulo }}
            <template v-if="evento.registroId !== null && evento.registroId !== undefined">
              #{{ evento.registroId }}
            </template>
          </strong>
        </div>

        <div>
          <span>De onde</span>
          <strong class="pg-mono">
            {{ evento.usuario?.ip ?? 'não registrado' }}
          </strong>
        </div>
      </div>

      <div
        v-if="!linhas.length"
        class="aud-semlado"
      >
        <strong>Esta ação não altera dados.</strong>
        É um evento de acesso, então não há "antes" e "depois" para comparar.
      </div>

      <div
        v-else
        class="aud-modal-secao"
      >
        <div class="aud-secao-topo">
          <h3>
            O que mudou
            <template v-if="mudadas.length">
              ({{ mudadas.length }}
              {{ mudadas.length === 1 ? 'campo' : 'campos' }})
            </template>
          </h3>

          <button
            v-if="linhas.length > mudadas.length"
            type="button"
            class="aud-link-todos"
            @click="verTodos = !verTodos"
          >
            {{ verTodos ? 'ver só o que mudou' : `ver todos os ${linhas.length} campos` }}
          </button>
        </div>

        <p
          v-if="!mudadas.length && !verTodos"
          class="aud-semlado"
        >
          <strong>Nenhum campo mudou de valor nesta ação.</strong>
          O registro foi gravado na trilha, mas os dois lados são idênticos.
        </p>

        <div
          v-else
          class="aud-dtab"
        >
          <div class="aud-dh"></div>
          <div class="aud-dh">Antes</div>
          <div class="aud-dh">Depois</div>

          <template
            v-for="linha in linhasVisiveis"
            :key="linha.chave"
          >
            <div class="aud-dk">
              {{ linha.rotulo }}
            </div>

            <div
              class="aud-dv aud-dv--a"
              :class="{ 'aud-dv--dif': linha.mudou }"
            >
              <span
                v-if="linha.antes.fraco"
                class="aud-nd"
              >
                {{ linha.antes.texto }}
              </span>
              <span
                v-else
                :class="{ 'pg-mono': linha.antes.mono }"
              >
                {{ linha.antes.texto }}
              </span>
            </div>

            <div
              class="aud-dv aud-dv--b"
              :class="{ 'aud-dv--dif': linha.mudou }"
            >
              <span
                v-if="linha.depois.fraco"
                class="aud-nd"
              >
                {{ linha.depois.texto }}
              </span>
              <span
                v-else
                :class="{ 'pg-mono': linha.depois.mono }"
              >
                {{ linha.depois.texto }}
              </span>
            </div>
          </template>
        </div>
      </div>

      <div
        v-if="evento.usuario?.automatico"
        class="aud-consq"
      >
        <span
          class="aud-ci"
          aria-hidden="true"
        >
          A
        </span>

        <div>
          <strong>Feito pelo pipeline, não por uma pessoa.</strong>
          A ação foi executada pela automação do Airflow, por isso não há uma conta
          de usuário associada a ela.
        </div>
      </div>

      <div
        v-if="evento.entidade === 'VERSAO' && evento.novos?.acao === 'REPROVACAO'"
        class="aud-consq"
      >
        <span
          class="aud-ci"
          aria-hidden="true"
        >
          !
        </span>

        <div>
          <strong>Esta versão foi reprovada.</strong>
          Os dados gravados registram uma reprovação na conferência de qualidade,
          então a versão não chegou a ficar vigente.
        </div>
      </div>

      <div
        v-if="
          evento.entidade === 'USUARIO' &&
          evento.operacao === 'UPDATE' &&
          evento.antigos?.per_id !== evento.novos?.per_id
        "
        class="aud-consq"
      >
        <span
          class="aud-ci"
          aria-hidden="true"
        >
          !
        </span>

        <div>
          <strong>Mudança de nível de acesso.</strong>
          Esta ação alterou o que a pessoa passa a poder fazer no sistema.
        </div>
      </div>

      <div class="pg-modal-rodape">
        <span class="aud-rodape-nota">
          Registro nº {{ evento.id }} · a trilha de auditoria não pode ser alterada
        </span>

        <button
          type="button"
          class="pg-botao"
          @click="emit('fechar')"
        >
          Fechar
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped src="../assets/css/auditoria-linhagem.css"></style>

<style scoped>
.aud-frase {
  margin: 0 0 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.aud-frase strong {
  font-size: 1.05rem;
  line-height: 1.45;
  font-weight: 700;
}

.aud-frase-quando {
  font-size: 0.85rem;
  opacity: 0.72;
}

.aud-secao-topo {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.aud-secao-topo h3 {
  margin: 0;
}

.aud-link-todos {
  background: none;
  border: 0;
  padding: 0;
  font: inherit;
  font-size: 0.85rem;
  cursor: pointer;
  color: inherit;
  opacity: 0.75;
  text-decoration: underline;
}

.aud-link-todos:hover {
  opacity: 1;
}

.aud-rodape-nota {
  font-size: 0.8rem;
  opacity: 0.65;
}
</style>