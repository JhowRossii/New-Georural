<script setup>
import { computed, onMounted, ref } from 'vue'
import BarraNavegacao from '../components/BarraNavegacao.vue'
import { coletaService, mensagemErroColeta } from '../services/coletaService'

defineOptions({ name: 'EnvioEmLote' })

const pendentes = ref([])
const selecionados = ref(new Set())
const encerrarAoFim = ref(true)

const carregando = ref(false)
const processando = ref(false)
const erro = ref('')
const resposta = ref(null)

const disparaveis = computed(() => pendentes.value.filter((p) => p.disparavel !== false))
const todosMarcados = computed(
  () => disparaveis.value.length > 0 && disparaveis.value.every((p) => selecionados.value.has(p.arquivoId)),
)

const resumo = computed(() => {
  const itens = resposta.value?.itens ?? []
  const contagem = new Map()
  for (const item of itens) {
    const chave = item.desfecho ?? item.situacao ?? 'INDEFINIDO'
    contagem.set(chave, (contagem.get(chave) ?? 0) + 1)
  }
  return [...contagem.entries()].map(([desfecho, total]) => ({ desfecho, total }))
})

function marcar(id, ligado) {
  const novo = new Set(selecionados.value)
  if (ligado) novo.add(id)
  else novo.delete(id)
  selecionados.value = novo
}

function marcarTodos(ligado) {
  const novo = new Set(selecionados.value)
  for (const p of disparaveis.value) {
    if (ligado) novo.add(p.arquivoId)
    else novo.delete(p.arquivoId)
  }
  selecionados.value = novo
}

async function carregar() {
  carregando.value = true
  erro.value = ''

  try {
    pendentes.value = await coletaService.pendentes()
    const ids = new Set(pendentes.value.map((p) => p.arquivoId))
    selecionados.value = new Set([...selecionados.value].filter((id) => ids.has(id)))
  } catch (e) {
    erro.value = mensagemErroColeta(e)
  } finally {
    carregando.value = false
  }
}

async function processar() {
  if (processando.value || !selecionados.value.size) return

  processando.value = true
  erro.value = ''
  resposta.value = null

  try {
    resposta.value = await coletaService.processarLote([...selecionados.value], encerrarAoFim.value)
    selecionados.value = new Set()
  } catch (e) {
    erro.value = mensagemErroColeta(e)
  } finally {
    processando.value = false
    await carregar()
  }
}

function classeDesfecho(valor) {
  const codigo = String(valor ?? '').toUpperCase()
  if (['ACEITO', 'CONCLUIDA', 'SUCESSO', 'PROCESSADO'].includes(codigo)) return 'pg-selo--sucesso'
  if (['DUPLICADO', 'COM_RESSALVA', 'IGNORADO'].includes(codigo)) return 'pg-selo--aviso'
  if (['ERRO', 'FALHOU', 'RECUSADO'].includes(codigo)) return 'pg-selo--erro'
  return ''
}
</script>

<template>
  <div class="pg-layout">
    <BarraNavegacao />

    <main class="pg-pagina">
      <header class="pg-cabecalho">
        <h1>Processar em lote</h1>
      </header>

      <section class="pg-filtros" aria-label="Ações do lote">
        <button type="button" class="pg-botao" :disabled="carregando || processando" @click="carregar">
          {{ carregando ? 'Atualizando...' : 'Atualizar lista' }}
        </button>

        <label class="lote-opcao">
          <input v-model="encerrarAoFim" type="checkbox" :disabled="processando" />
          <span>Encerrar a rodada de cada arquivo ao terminar</span>
        </label>

        <button
          type="button"
          class="pg-botao pg-botao--principal"
          :disabled="processando || carregando || !selecionados.size"
          @click="processar"
        >
          {{ processando ? 'Processando...' : `Processar ${selecionados.size} selecionado(s)` }}
        </button>
      </section>

      <p v-if="erro" class="pg-bloco" role="alert">{{ erro }}</p>

      <section v-if="resposta" class="pg-bloco">
        <div class="pg-bloco-topo">
          <h2>Resultado do lote</h2>
          <span>{{ (resposta.itens ?? []).length }} arquivo(s)</span>
        </div>

        <p class="lote-resumo">
          <span v-for="r in resumo" :key="r.desfecho" class="pg-selo" :class="classeDesfecho(r.desfecho)">
            {{ r.desfecho }}: {{ r.total }}
          </span>
        </p>

        <div class="pg-rolagem">
          <table class="pg-tabela">
            <thead>
              <tr>
                <th>Arquivo</th>
                <th>Desfecho</th>
                <th>Rodada</th>
                <th>Motivo</th>
              </tr>
            </thead>

            <tbody>
              <tr v-for="item in resposta.itens ?? []" :key="item.arquivoId">
                <td>
                  <strong>{{ item.nome ?? `#${item.arquivoId}` }}</strong>
                </td>
                <td>
                  <span class="pg-selo" :class="classeDesfecho(item.desfecho ?? item.situacao)">
                    {{ item.desfecho ?? item.situacao ?? '—' }}
                  </span>
                </td>
                <td class="pg-mono">{{ item.rodada ?? '—' }}</td>
                <td>{{ item.motivo ?? item.porQue ?? '' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section class="pg-bloco">
        <div class="pg-bloco-topo">
          <h2>Arquivos aguardando processamento</h2>
          <span>{{ pendentes.length }}</span>
        </div>

        <div class="pg-rolagem">
          <table class="pg-tabela">
            <thead>
              <tr>
                <th class="lote-check">
                  <input
                    type="checkbox"
                    :checked="todosMarcados"
                    :disabled="processando || !disparaveis.length"
                    aria-label="Selecionar todos"
                    @change="marcarTodos($event.target.checked)"
                  />
                </th>
                <th>Arquivo</th>
                <th>Conjunto</th>
                <th>Parou em</th>
                <th>Por quê</th>
              </tr>
            </thead>

            <tbody>
              <tr v-if="carregando">
                <td colspan="5" class="pg-vazio">Carregando...</td>
              </tr>

              <tr v-else-if="!pendentes.length">
                <td colspan="5" class="pg-vazio">
                  Nenhum arquivo aguardando. Tudo que foi recebido já passou pelo tratamento.
                </td>
              </tr>

              <tr v-for="p in pendentes" v-else :key="p.arquivoId">
                <td class="lote-check">
                  <input
                    type="checkbox"
                    :checked="selecionados.has(p.arquivoId)"
                    :disabled="processando || p.disparavel === false"
                    :aria-label="`Selecionar ${p.nome}`"
                    @change="marcar(p.arquivoId, $event.target.checked)"
                  />
                </td>
                <td>
                  <strong>{{ p.nome }}</strong>
                  <small class="pg-mono">#{{ p.arquivoId }}</small>
                </td>
                <td>{{ p.conjunto ?? p.conjuntoNome ?? '—' }}</td>
                <td>
                  <span v-if="p.ultimaEtapa" class="pg-selo">
                    {{ p.ultimaEtapa }} · {{ p.ultimaSituacao }}
                  </span>
                  <span v-else>Nunca entrou no pipeline</span>
                </td>
                <td>{{ p.porQue }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped>
.lote-opcao {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 0.9rem;
}

.lote-check {
  width: 2.5rem;
  text-align: center;
}

.lote-resumo {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin: 0 0 12px;
}
</style>