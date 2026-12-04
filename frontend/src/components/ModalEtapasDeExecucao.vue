<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

import { operacaoService } from '../services/PainelOperacaoService'

const props = defineProps({
  execucao: { type: Object, required: true },
})

const emit = defineEmits(['fechar'])

const ETAPAS = ['INGESTAO', 'VALIDACAO', 'TRATAMENTO', 'CALCULO', 'QUALIDADE', 'PUBLICACAO']

const etapas = ref([])
const abertaAtual = ref(null)
const carregando = ref(false)
const erro = ref('')

let sequencia = 0
function fmtData(valor) {
  if (!valor) return '—'
  const data = new Date(valor)
  if (Number.isNaN(data.getTime())) return String(valor)
  return data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
}

function fmtDuracao(segundos) {
  if (segundos == null) return '—'
  if (segundos < 60) return `${segundos}s`
  return `${Math.floor(segundos / 60)}m ${String(segundos % 60).padStart(2, '0')}s`
}

function apresentarSituacao(valor) {
  const mapa = {
    CONCLUIDA: ['sucesso', 'Concluída'],
    COM_RESSALVA: ['aviso', 'Com ressalva'],
    FALHOU: ['erro', 'Falhou'],
    EM_ANDAMENTO: ['roxo', 'Em andamento'],
    PENDENTE: ['roxo', 'Aguardando'],
    NAO_APLICAVEL: ['neutro', 'Não se aplica'],
    NAO_RODOU: ['neutro', 'Não rodou'],
    BLOQUEADA: ['erro', 'Bloqueada'],
    PUBLICADA: ['sucesso', 'Publicada'],
    INCONSISTENTE: ['erro', 'Inconsistente'],
  }

  const [classe, texto] = mapa[valor] ?? ['neutro', valor || '—']
  return { classe, texto }
}

function montarEtapas(registros, requerIndicador, aberta) {
  const ultimas = ETAPAS.map(nome => registros.filter(r => r.nome === nome).sort((a,b) => b.tentativa-a.tentativa)[0])
  let impedimento = ''
  let pendencia = ''
  return ETAPAS.map((nome, i) => {
    const atual = ultimas[i]
    const anterior = ultimas[i-1]
    const base = { ordem: i+1, nome, tentativa: atual?.tentativa ?? 0,
      duracao: fmtDuracao(atual?.iniciadaEm && atual?.encerradaEm ? Math.max(0, Math.floor((new Date(atual.encerradaEm)-new Date(atual.iniciadaEm))/1000)) : null) }
    if (!atual) {
      if (!aberta && !impedimento) return {...base, situacao: "INCONSISTENTE", mensagem: "Rodada encerrada com etapa obrigatória ausente."}
      const situacao = impedimento ? 'BLOQUEADA' : pendencia ? 'NAO_RODOU' : 'PENDENTE'
      const mensagem = impedimento ? `Etapa anterior sem aprovação: ${impedimento}.` : situacao === 'PENDENTE' ? (nome === 'CALCULO' ? 'Aguardando definição do indicador e das bases necessárias.' : nome === 'PUBLICACAO' ? 'Aguardando publicação pelo gestor.' : 'Aguardando execução.') : `Aguardando etapa anterior: ${pendencia}.`
      pendencia ||= nome
      return {...base, situacao, mensagem}
    }
    const foraDeOrdem = anterior?.encerradaEm && atual.iniciadaEm && new Date(atual.iniciadaEm) < new Date(anterior.encerradaEm)
    const versaoDivergente = ['QUALIDADE','PUBLICACAO'].includes(nome) && (!atual.resultado?.versaoId || String(atual.resultado.versaoId) !== String(anterior?.resultado?.versaoId))
    const sucesso = ['CONCLUIDA','COM_RESSALVA'].includes(atual.situacao)
    const inconsistente = sucesso && (impedimento || pendencia || foraDeOrdem || versaoDivergente)
    const situacao = inconsistente ? 'INCONSISTENTE' : nome === 'PUBLICACAO' && atual.situacao === 'CONCLUIDA' ? 'PUBLICADA' : atual.situacao
    const mensagem = inconsistente ? `Histórico: ${atual.situacao}. Cadeia inválida (${impedimento || pendencia || (foraDeOrdem ? 'tentativa desatualizada' : 'versão divergente')}). ${atual.mensagem || ''}` : atual.mensagem || '—'
    if (atual.situacao === 'EM_ANDAMENTO') pendencia ||= nome
    if ((!sucesso && atual.situacao !== 'EM_ANDAMENTO') || inconsistente || (nome === 'VALIDACAO' && (atual.resultado?.aptoParaTratamento !== true || atual.resultado?.versaoSelecao !== 2)) || (nome === 'QUALIDADE' && atual.resultado?.aprovada !== true)) impedimento ||= nome
    return {...base, situacao, mensagem}
  })
}

async function carregar() {
  const minha = ++sequencia

  carregando.value = true
  erro.value = ''

  try {
    const registros = await operacaoService.etapas(props.execucao.rodada)
    if (minha !== sequencia) return
    if (!Array.isArray(registros?.etapas)) throw new Error('Resposta inválida da rodada.')
    abertaAtual.value = registros.aberta
    etapas.value = montarEtapas(registros.etapas, registros.requerIndicador, registros.aberta)
  } catch (e) {
    if (minha !== sequencia) return
    erro.value = e.message
    etapas.value = []
  } finally {
    if (minha === sequencia) carregando.value = false
  }
}

watch(() => props.execucao.rodada, () => {
  carregar()
}, { immediate: true })

function aoPressionarTecla(evento) {
  if (evento.key === 'Escape') emit('fechar')
}

onMounted(() => document.addEventListener('keydown', aoPressionarTecla))

onBeforeUnmount(() => {
  sequencia++
  document.removeEventListener('keydown', aoPressionarTecla)
})
</script>

<template>
  <div class="pg-modal" role="dialog" aria-modal="true" @click.self="emit('fechar')">
    <div class="pg-modal-caixa">
      <header>
        <div>
          <h2>{{ execucao.conjuntoNome }} — {{ execucao.arquivoNome }}</h2>
          <p>
            {{ fmtData(execucao.abertaEm) }} ·
            {{ (abertaAtual ?? execucao.aberta) ? 'rodada aberta' : 'rodada encerrada' }}<br />
            Identificador da execução: <code class="pg-mono">{{ execucao.rodada }}</code>
          </p>
        </div>

        <button type="button" class="pg-botao" @click="emit('fechar')">Fechar</button>
      </header>

      <p v-if="erro" class="pg-erro" role="alert">{{ erro }}</p>

      <p v-if="carregando" class="pg-vazio">Carregando etapas...</p>

      <div v-else-if="etapas.length" class="pg-rolagem">
        <table class="pg-tabela">
          <thead>
            <tr>
              <th>Etapa</th>
              <th>Situação</th>
              <th class="num">Tentativa</th>
              <th class="num">Duração</th>
              <th>Mensagem</th>
            </tr>
          </thead>

          <tbody>
            <tr v-for="et in etapas" :key="et.ordem">
              <td><strong>{{ et.ordem }}. {{ et.nome }}</strong></td>

              <td>
                <span class="pg-selo" :class="`pg-selo--${apresentarSituacao(et.situacao).classe}`">
                  {{ apresentarSituacao(et.situacao).texto }}
                </span>
              </td>

              <td class="num">{{ et.tentativa || '—' }}</td>
              <td class="num">{{ et.duracao }}</td>
              <td>{{ et.mensagem }}</td>

            </tr>
          </tbody>
        </table>
      </div>


      <div class="pg-modal-rodape">
        <span class="pg-ajuda pg-ajuda--solta">Esta é a visão resumida da rodada.</span>

        <RouterLink :to="{ name: 'AuditoriaDados', query: { arquivoId: execucao.arquivoId, rodada: execucao.rodada } }" class="pg-botao pg-botao--principal">
          Ver completo na linhagem e auditoria
        </RouterLink>
      </div>
    </div>
  </div>
</template>

<style scoped src="../assets/css/modal-etapas-exeucao-operacao.css"></style>
