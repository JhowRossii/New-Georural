<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'

import BarraNavegacao from '../components/BarraNavegacao.vue'
import FormularioFonte from '../components/FormularioFonte.vue'
import FormularioConjunto from '../components/FormularioConjunto.vue'
import ToastMensagem from '../components/ToastMensagem.vue'
import ModalConfirmacao from '../components/ModalConfirmacao.vue'

import {
  normalizarBusca as normalizar,
  formatarDataHora,
  quantidadeConjuntos,
} from '../services/cadastroService'

import { rotuloEsfera } from '../services/fonteService'
import { situacaoDe, formasDeEntrada, periodicidades } from '../services/conjuntoService'
import { criarControleCadastros } from '../services/cadastrosControleService'

defineOptions({ name: 'CadastrosDados' })

const controle = criarControleCadastros()

const {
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
} = controle

onMounted(() => {
  Promise.allSettled([
    controle.carregarFontes(),
    controle.carregarConjuntos(),
    controle.carregarTipos(),
  ])
})

onBeforeUnmount(controle.destruir)

const aba = ref('fontes')
const buscaFonte = ref('')
const buscaConjunto = ref('')
const filtroFonte = ref('')

const formularioFonteAberto = ref(false)
const fonteEmEdicao = ref(null)

const formularioConjuntoAberto = ref(false)
const fonteIdNovoConjunto = ref('')
const conjuntoEmEdicao = ref(null)

const botaoAbaFontes = ref(null)
const botaoAbaConjuntos = ref(null)

const notificacao = ref(null)
const confirmacao = ref(null)
const confirmacaoEnviada = ref(false)

let sequenciaNotificacao = 0

const salvando = computed(
  () =>
    salvandoFonte.value ||
    salvandoConjunto.value ||
    alterandoSituacao.value ||
    confirmacaoEnviada.value,
)

const modalAberto = computed(
  () =>
    formularioFonteAberto.value ||
    formularioConjuntoAberto.value ||
    confirmacao.value !== null,
)

function notificar(mensagem, tipo = 'sucesso') {
  if (typeof mensagem !== 'string' || !mensagem.trim()) return

  const tipoValido = ['sucesso', 'erro', 'aviso'].includes(tipo) ? tipo : 'aviso'

  notificacao.value = {
    id: ++sequenciaNotificacao,
    mensagem: mensagem.trim(),
    tipo: tipoValido,
    // Erro fica na tela ate a pessoa fechar: ela precisa conseguir ler
    // e anotar o codigo de correlacao.
    duracao: tipoValido === 'sucesso' ? 5000 : 0,
  }
}

function fecharNotificacao() {
  notificacao.value = null
}

watch(
  () => feedback.value,
  (retorno) => {
    if (retorno) notificar(retorno.mensagem, retorno.tipo)
  },
  { immediate: true },
)

function selecionarAba(nome) {
  aba.value = nome
}

function navegarAbas(evento) {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(evento.key)) return

  evento.preventDefault()

  if (evento.key === 'Home') aba.value = 'fontes'
  else if (evento.key === 'End') aba.value = 'conjuntos'
  else aba.value = aba.value === 'fontes' ? 'conjuntos' : 'fontes'

  if (aba.value === 'fontes') botaoAbaFontes.value?.focus()
  else botaoAbaConjuntos.value?.focus()
}

const fontesFiltradas = computed(() => {
  const termo = normalizar(buscaFonte.value)

  return fontes.value.filter((fonte) =>
    normalizar(`${fonte.nome} ${fonte.sigla}`).includes(termo),
  )
})

const conjuntosFiltrados = computed(() => {
  const termo = normalizar(buscaConjunto.value)

  return conjuntos.value.filter(
    (conjunto) =>
      normalizar(`${conjunto.nome} ${conjunto.tipoNome}`).includes(termo) &&
      (filtroFonte.value === '' ||
        String(conjunto.fonteId) === String(filtroFonte.value)),
  )
})

function obterFonte(id) {
  return fontes.value.find((fonte) => String(fonte.id) === String(id))
}

function quantidadeCadastrada(fonte) {
  return quantidadeConjuntos(fonte, conjuntos.value)
}

function rotuloPeriodicidade(valor) {
  return periodicidades.find((item) => item.valor === valor)?.nome ?? valor
}

function rotuloEntrada(valor) {
  return formasDeEntrada.find((item) => item.valor === valor)?.nome ?? valor
}

// Um botao so: em uso vira arquivado, arquivado volta para uso.
const passos = {
  ATIVO: { situacao: 'ARQUIVADO', rotulo: 'Arquivar', perigo: true },
  ARQUIVADO: { situacao: 'ATIVO', rotulo: 'Reativar', perigo: false },
}

function proximoPasso(conjunto) {
  return passos[conjunto.situacao] ?? null
}

function abrirFormularioFonte() {
  if (carregando.value || salvando.value || modalAberto.value) return

  fonteEmEdicao.value = null
  formularioFonteAberto.value = true
}

function editarFonte(fonte) {
  if (salvando.value || modalAberto.value) return

  fonteEmEdicao.value = fonte
  formularioFonteAberto.value = true
}

function fecharFormularioFonte() {
  if (salvandoFonte.value) return

  formularioFonteAberto.value = false
  fonteEmEdicao.value = null
}

async function solicitarCadastroFonte(dados) {
  if (salvando.value) return
  if (await controle.salvarFonte(dados)) fecharFormularioFonte()
}

function abrirFormularioConjunto(fonte = null) {
  if (
    carregando.value ||
    carregandoConjuntos.value ||
    salvando.value ||
    modalAberto.value
  ) {
    return
  }

  if (!tipos.value.length) {
    notificar(
      'Os tipos de camada não carregaram. Recarregue a página antes de ' +
      'cadastrar um conjunto.',
      'erro',
    )
    return
  }

  conjuntoEmEdicao.value = null
  fonteIdNovoConjunto.value = fonte?.id ?? ''
  formularioConjuntoAberto.value = true
}

function editarConjunto(conjunto) {
  if (salvando.value || modalAberto.value) return

  conjuntoEmEdicao.value = conjunto
  fonteIdNovoConjunto.value = conjunto.fonteId
  formularioConjuntoAberto.value = true
}

function fecharFormularioConjunto() {
  if (salvandoConjunto.value) return

  formularioConjuntoAberto.value = false
  fonteIdNovoConjunto.value = ''
  conjuntoEmEdicao.value = null
}

async function solicitarCadastroConjunto(dados) {
  if (salvando.value) return
  if (await controle.salvarConjunto(dados)) fecharFormularioConjunto()
}

// Desativar fonte e mudar situacao de conjunto passam pela mesma
// confirmacao: as duas mexem no que outras telas enxergam.
function pedirConfirmacao(pedido) {
  if (salvando.value || modalAberto.value) return

  confirmacaoEnviada.value = false
  confirmacao.value = pedido
}

function alterarSituacaoFonte(fonte) {
  if (salvando.value || modalAberto.value) return

  if (!fonte.ativa) {
    controle.alterarSituacaoFonte(fonte)
    return
  }

  pedirConfirmacao({
    titulo: 'Desativar fonte',
    mensagem: `Deseja desativar a fonte “${fonte.nome}”?`,
    aviso:
      'Os conjuntos dela continuam cadastrados, mas não aceitam novos ' +
      'dados enquanto a fonte estiver desativada.',
    executar: () => controle.alterarSituacaoFonte(fonte),
  })
}

const avisos = {
  ARQUIVADO:
    'O conjunto deixa de aceitar dado novo. O cadastro e tudo que já ' +
    'foi ingerido por ele continuam guardados, e dá para reativar depois.',
  ATIVO: 'O conjunto volta a valer e pode receber dado de novo.',
}

function mudarSituacaoConjunto(conjunto, situacao) {
  if (salvando.value || modalAberto.value) return

  const destino = situacaoDe(situacao).nome.toLowerCase()

  pedirConfirmacao({
    titulo: `Mudar para ${destino}`,
    mensagem: `Deseja passar “${conjunto.nome}” para ${destino}?`,
    aviso: avisos[situacao] ?? '',
    executar: () => controle.alterarSituacaoConjunto(conjunto, situacao),
  })
}

function cancelarConfirmacao() {
  if (confirmacaoEnviada.value || alterandoSituacao.value) return
  confirmacao.value = null
}

async function confirmar() {
  if (!confirmacao.value || confirmacaoEnviada.value) return

  confirmacaoEnviada.value = true

  const sucesso = await confirmacao.value.executar()

  confirmacaoEnviada.value = false
  if (sucesso) confirmacao.value = null
}

function limparFiltrosConjuntos() {
  buscaConjunto.value = ''
  filtroFonte.value = ''
}
</script>

<template>
  <BarraNavegacao />

  <main class="cadastros-pagina">
    <div
      class="cadastros-abas-linha"
      role="tablist"
      aria-label="Cadastros de dados"
      @keydown="navegarAbas"
    >
      <button
        id="aba-fontes"
        ref="botaoAbaFontes"
        type="button"
        role="tab"
        aria-controls="painel-fontes"
        :aria-selected="aba === 'fontes'"
        :tabindex="aba === 'fontes' ? 0 : -1"
        :class="{ 'cadastros-aba--ativa': aba === 'fontes' }"
        @click="selecionarAba('fontes')"
      >
        Fontes
        <span>{{ fontes.length }}</span>
      </button>

      <button
        id="aba-conjuntos"
        ref="botaoAbaConjuntos"
        type="button"
        role="tab"
        aria-controls="painel-conjuntos"
        :aria-selected="aba === 'conjuntos'"
        :tabindex="aba === 'conjuntos' ? 0 : -1"
        :class="{ 'cadastros-aba--ativa': aba === 'conjuntos' }"
        @click="selecionarAba('conjuntos')"
      >
        Conjuntos de dados
        <span>{{ conjuntos.length }}</span>
      </button>
    </div>

    <section
      id="painel-fontes"
      v-show="aba === 'fontes'"
      role="tabpanel"
      aria-labelledby="aba-fontes"
      :aria-busy="carregando"
    >
      <header class="cadastros-cabecalho cadastros-secao">
        <div>
          <h1>Fontes de dados</h1>
          <p>Os órgãos que produzem o dado que entra na plataforma.</p>
        </div>

        <button
          type="button"
          class="cadastros-botao cadastros-botao--principal"
          :disabled="carregando || salvando"
          v-autorizado="'operar'"
          @click="abrirFormularioFonte"
        >
          <span aria-hidden="true">+</span>
          Nova fonte
        </button>
      </header>

      <div class="cadastros-painel">
        <div v-if="carregando" class="cadastros-estado" role="status">
          <span class="cadastros-spinner" aria-hidden="true"></span>
          <h3>Carregando fontes</h3>
          <p>Aguarde enquanto os dados são consultados.</p>
        </div>

        <div v-else-if="erro" class="cadastros-estado cadastros-estado--erro" role="alert">
          <h3>Não foi possível carregar as fontes</h3>
          <p>{{ erro }}</p>

          <button
            type="button"
            class="cadastros-botao cadastros-botao--principal"
            :disabled="salvando"
            @click="controle.carregarFontes()"
          >
            Tentar novamente
          </button>
        </div>

        <div v-else-if="!fontes.length" class="cadastros-estado" role="status">
          <h3>Nenhuma fonte cadastrada</h3>
          <p>Comece por aqui: toda ingestão parte de uma fonte.</p>
        </div>

        <template v-else>
          <div class="cadastros-filtros">
            <label class="cadastros-busca">
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                aria-hidden="true"
              >
                <circle cx="10.5" cy="10.5" r="6.5" />
                <path d="m16 16 4 4" />
              </svg>

              <input
                v-model="buscaFonte"
                type="search"
                aria-label="Buscar fonte pelo nome ou sigla"
                placeholder="Buscar fonte pelo nome ou sigla..."
              />
            </label>
          </div>

          <div v-if="!fontesFiltradas.length" class="cadastros-estado" role="status">
            <h3>Nenhuma fonte encontrada</h3>
            <p>Nenhuma fonte corresponde à busca “{{ buscaFonte.trim() }}”.</p>

            <button type="button" class="cadastros-botao" @click="buscaFonte = ''">
              Limpar busca
            </button>
          </div>

          <div v-else class="cadastros-tabela-container">
            <table class="cadastros-tabela">
              <thead>
                <tr>
                  <th scope="col">Fonte</th>
                  <th scope="col">Sigla</th>
                  <th scope="col">Conjuntos</th>
                  <th scope="col">Cadastrada por</th>
                  <th scope="col">Cadastrada em</th>
                  <th scope="col">Ações</th>
                </tr>
              </thead>

              <tbody>
                <tr
                  v-for="fonte in fontesFiltradas"
                  :key="fonte.id"
                  :class="{ 'cadastros-linha--inativa': !fonte.ativa }"
                >
                  <td>
                    <strong>{{ fonte.nome }}</strong>
                    <small>{{ rotuloEsfera(fonte.esfera) }}</small>

                    <a
                      v-if="fonte.url"
                      class="cadastros-link"
                      :href="fonte.url"
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      Página oficial
                    </a>

                    <span v-if="!fonte.ativa" class="cadastros-chip">Inativa</span>
                  </td>

                  <td>
                    <span class="cadastros-chip cadastros-chip--roxo">
                      {{ fonte.sigla }}
                    </span>
                  </td>

                  <td>
                    <span class="cadastros-chip cadastros-chip--sucesso">
                      {{ quantidadeCadastrada(fonte) }}
                      {{ quantidadeCadastrada(fonte) === 1 ? 'conjunto' : 'conjuntos' }}
                    </span>
                  </td>

                  <td>{{ fonte.cadastradaPor }}</td>
                  <td>{{ formatarDataHora(fonte.cadastradaEm) }}</td>

                  <td>
                    <div class="cadastros-acoes">
                      <button
                        type="button"
                        class="cadastros-botao"
                        :disabled="salvando"
                        :aria-label="`Editar ${fonte.nome}`"
                        v-autorizado="'operar'"
                        @click="editarFonte(fonte)"
                      >
                        Editar
                      </button>

                      <button
                        type="button"
                        class="cadastros-botao"
                        :class="{ 'cadastros-botao--perigo': fonte.ativa }"
                        :disabled="salvando"
                        :aria-label="`${fonte.ativa ? 'Desativar' : 'Reativar'} ${fonte.nome}`"
                        v-autorizado="'gerir'"
                        @click="alterarSituacaoFonte(fonte)"
                      >
                        {{ fonte.ativa ? 'Desativar' : 'Reativar' }}
                      </button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
      </div>
    </section>

    <section
      id="painel-conjuntos"
      v-show="aba === 'conjuntos'"
      role="tabpanel"
      aria-labelledby="aba-conjuntos"
      :aria-busy="carregandoConjuntos"
    >
      <header class="cadastros-cabecalho cadastros-secao">
        <div>
          <h1>Conjuntos de dados</h1>
          <p>Cada camada que entra na plataforma, com a origem documentada.</p>
        </div>

        <button
          type="button"
          class="cadastros-botao cadastros-botao--principal"
          :disabled="carregando || carregandoConjuntos || salvando || !fontes.length"
          v-autorizado="'operar'"
          @click="abrirFormularioConjunto()"
        >
          <span aria-hidden="true">+</span>
          Novo conjunto
        </button>
      </header>

      <div class="cadastros-painel">
        <div v-if="carregandoConjuntos" class="cadastros-estado" role="status">
          <span class="cadastros-spinner" aria-hidden="true"></span>
          <h3>Carregando conjuntos</h3>
          <p>Aguarde enquanto os dados são consultados.</p>
        </div>

        <div
          v-else-if="erroConjuntos"
          class="cadastros-estado cadastros-estado--erro"
          role="alert"
        >
          <h3>Não foi possível carregar os conjuntos</h3>
          <p>{{ erroConjuntos }}</p>

          <button
            type="button"
            class="cadastros-botao cadastros-botao--principal"
            :disabled="salvando"
            @click="controle.carregarConjuntos(); controle.carregarTipos()"
          >
            Tentar novamente
          </button>
        </div>

        <div v-else-if="!fontes.length" class="cadastros-estado" role="status">
          <h3>Cadastre uma fonte primeiro</h3>
          <p>Todo conjunto pertence a uma fonte, então ela vem antes.</p>

          <button type="button" class="cadastros-botao" @click="selecionarAba('fontes')">
            Ir para fontes
          </button>
        </div>

        <div v-else-if="!conjuntos.length" class="cadastros-estado" role="status">
          <h3>Nenhum conjunto cadastrado</h3>
          <p>Vincule a primeira camada de dados a uma das fontes.</p>
        </div>

        <template v-else>
          <div class="cadastros-filtros">
            <label class="cadastros-busca">
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                aria-hidden="true"
              >
                <circle cx="10.5" cy="10.5" r="6.5" />
                <path d="m16 16 4 4" />
              </svg>

              <input
                v-model="buscaConjunto"
                type="search"
                aria-label="Buscar conjunto"
                placeholder="Buscar conjunto..."
              />
            </label>

            <select
              v-model="filtroFonte"
              class="cadastros-select"
              aria-label="Filtrar conjuntos por fonte"
            >
              <option value="">Todas as fontes</option>

              <option v-for="fonte in fontes" :key="fonte.id" :value="fonte.id">
                {{ fonte.sigla }}
              </option>
            </select>
          </div>

          <div v-if="!conjuntosFiltrados.length" class="cadastros-estado" role="status">
            <h3>Nenhum conjunto encontrado</h3>
            <p>Nenhum conjunto corresponde aos filtros.</p>

            <button type="button" class="cadastros-botao" @click="limparFiltrosConjuntos">
              Limpar filtros
            </button>
          </div>

          <div v-else class="cadastros-tabela-container">
            <table class="cadastros-tabela">
              <thead>
                <tr>
                  <th scope="col">Conjunto</th>
                  <th scope="col">Fonte</th>
                  <th scope="col">Situação</th>
                  <th scope="col">Entrada</th>
                  <th scope="col">Cadastrado por</th>
                  <th scope="col">Ações</th>
                </tr>
              </thead>

              <tbody>
                <tr
                  v-for="conjunto in conjuntosFiltrados"
                  :key="conjunto.id"
                  :class="{
                    'cadastros-linha--inativa':
                      conjunto.situacao === 'ARQUIVADO' ||
                      obterFonte(conjunto.fonteId)?.ativa === false,
                  }"
                >
                  <td>
                    <strong>{{ conjunto.nome }}</strong>

                    <small>
                      {{ conjunto.tipoNome }} ·
                      {{ rotuloPeriodicidade(conjunto.periodicidade) }} ·
                      EPSG:{{ conjunto.srs }}
                    </small>

                    <span
                      v-if="obterFonte(conjunto.fonteId)?.ativa === false"
                      class="cadastros-chip cadastros-chip--aviso"
                    >
                      Fonte inativa
                    </span>
                  </td>

                  <td>
                    <span class="cadastros-chip cadastros-chip--roxo">
                      {{ conjunto.fonteSigla || '—' }}
                    </span>
                  </td>

                  <td>
                    <span
                      class="cadastros-chip"
                      :class="{
                        'cadastros-chip--sucesso': conjunto.situacao === 'ATIVO',
                      }"
                    >
                      {{ situacaoDe(conjunto.situacao).nome }}
                    </span>
                  </td>

                  <td>
                    {{ rotuloEntrada(conjunto.formaEntrada) }}

                    <small v-if="conjunto.apiEndpoint" class="cadastros-mono">
                      {{ conjunto.apiFormato }}
                    </small>
                  </td>

                  <td>{{ conjunto.cadastradoPor }}</td>

                  <td>
                    <div class="cadastros-acoes">
                      <button
                        type="button"
                        class="cadastros-botao"
                        :disabled="salvando || conjunto.situacao === 'ARQUIVADO'"
                        :aria-label="`Editar ${conjunto.nome}`"
                        v-autorizado="'operar'"
                        @click="editarConjunto(conjunto)"
                      >
                        Editar
                      </button>

                      <button
                        v-if="proximoPasso(conjunto)"
                        type="button"
                        class="cadastros-botao"
                        :class="{ 'cadastros-botao--perigo': proximoPasso(conjunto).perigo }"
                        :disabled="salvando"
                        :aria-label="`${proximoPasso(conjunto).rotulo} ${conjunto.nome}`"
                        v-autorizado="'operar'"
                        @click="mudarSituacaoConjunto(conjunto, proximoPasso(conjunto).situacao)"
                      >
                        {{ proximoPasso(conjunto).rotulo }}
                      </button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
      </div>
    </section>
  </main>

  <FormularioFonte
    v-if="formularioFonteAberto"
    :fonte="fonteEmEdicao"
    :fontes="fontes"
    :salvando="salvandoFonte"
    @fechar="fecharFormularioFonte"
    @salvar="solicitarCadastroFonte"
    @erro="(mensagem) => notificar(mensagem, 'erro')"
  />

  <FormularioConjunto
    v-if="formularioConjuntoAberto"
    :conjunto="conjuntoEmEdicao"
    :conjuntos="conjuntos"
    :fontes="fontes"
    :tipos="tipos"
    :fonte-id-inicial="fonteIdNovoConjunto"
    :salvando="salvandoConjunto"
    @fechar="fecharFormularioConjunto"
    @salvar="solicitarCadastroConjunto"
    @erro="(mensagem) => notificar(mensagem, 'erro')"
  />

  <ModalConfirmacao
    v-if="confirmacao"
    :titulo="confirmacao.titulo"
    :mensagem="confirmacao.mensagem"
    :aviso="confirmacao.aviso"
    :processando="confirmacaoEnviada || alterandoSituacao"
    @cancelar="cancelarConfirmacao"
    @confirmar="confirmar"
  />

  <ToastMensagem
    v-if="notificacao"
    :key="notificacao.id"
    :mensagem="notificacao.mensagem"
    :tipo="notificacao.tipo"
    :duracao="notificacao.duracao"
    @fechar="fecharNotificacao"
  />
</template>

<style scoped src="../assets/css/cadastros.css"></style>
