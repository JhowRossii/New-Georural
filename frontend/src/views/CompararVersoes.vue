<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import BarraNavegacao from '../components/BarraNavegacao.vue'
import {
  comparacaoVersoesService as service,
  mensagemErroComparacao,
  formatarValorComparacao as numero,
  rotulosComparacao as rotulos,
} from '../services/comparacaoVersoesService'

const versoes = ref([])
const sigla = ref('')
const versaoA = ref('')
const versaoB = ref('')
const apenasAlterados = ref(false)
const resultado = ref(null)
const carregando = ref(false)
const erro = ref('')
let controle
const indicadores = computed(() => [...new Set(versoes.value.map(v => v.indicador))])
const disponiveis = computed(() => versoes.value.filter(v => v.indicador === sigla.value))
const resumoCampos = {
  emComum: 'Comparáveis em comum', igual: 'Iguais', alterou: 'Alterados',
  saiu: 'Apenas em A', entrou: 'Apenas em B', ambiguo: 'Ambíguos',
}

function iniciar() {
  controle?.abort()
  controle = new AbortController()
  resultado.value = null
  erro.value = ''
  carregando.value = true
  return controle
}
async function carregar() {
  const atual = iniciar()
  try {
    const dados = await service.listarVersoes({ signal: atual.signal })
    if (atual.signal.aborted) return
    versoes.value = dados
    sigla.value = indicadores.value[0] ?? ''
    selecionarIndicador()
  } catch (e) {
    if (!atual.signal.aborted) erro.value = mensagemErroComparacao(e)
  } finally {
    if (controle === atual) carregando.value = false
  }
}
function selecionarIndicador() {
  controle?.abort()
  carregando.value = false
  resultado.value = null
  erro.value = ''
  versaoA.value = disponiveis.value[0]?.id ?? ''
  versaoB.value = disponiveis.value[1]?.id ?? ''
}
async function comparar(pagina = 0) {
  const atual = iniciar()
  try {
    const dados = await service.comparar(
      {
        indicador: sigla.value,
        versaoA: versaoA.value,
        versaoB: versaoB.value,
        apenasAlterados: apenasAlterados.value,
        pagina,
      },
      { signal: atual.signal },
    )
    if (!atual.signal.aborted) resultado.value = dados
  } catch (e) {
    if (!atual.signal.aborted) erro.value = mensagemErroComparacao(e)
  } finally {
    if (controle === atual) carregando.value = false
  }
}
function invalidar() {
  controle?.abort()
  carregando.value = false
  resultado.value = null
  erro.value = ''
}
onMounted(carregar)
onBeforeUnmount(() => controle?.abort())
</script>

<template>
  <div class="pg-layout">
    <BarraNavegacao />
    <main class="pg-pagina" :aria-busy="carregando">
      <header class="pg-cabecalho">
        <h1>O que mudou entre duas versões</h1>
      </header>
      <form class="pg-filtros" @submit.prevent="comparar(0)">
        <label class="pg-campo"
          ><span>Indicador</span
          ><select v-model="sigla" @change="selecionarIndicador">
            <option value="" disabled>Selecione</option>
            <option v-for="i in indicadores" :key="i" :value="i">
              {{ i }}
            </option>
          </select></label
        >
        <label v-for="lado in ['A', 'B']" :key="lado" class="pg-campo"
          ><span>Versão {{ lado }}</span>
          <select
            :value="lado === 'A' ? versaoA : versaoB"
            @change="
              (e) => {
                invalidar()
                lado === 'A' ? (versaoA = e.target.value) : (versaoB = e.target.value)
              }
            "
          >
            <option value="" disabled>Selecione</option>
            <option v-for="v in disponiveis" :key="v.id" :value="v.id">
              ID {{ v.id }} · {{ v.competencia }} · Regra v{{ v.regraVersao }} · {{ v.situacao }}
            </option>
          </select>
        </label>
        <label
          ><input v-model="apenasAlterados" type="checkbox" @change="invalidar" /> Somente alterados
          ou exclusivos</label
        >
        <button
          type="submit"
          :disabled="carregando || !versaoA || !versaoB || String(versaoA) === String(versaoB)"
        >
          Comparar
        </button>
      </form>
      <p v-if="carregando" role="status">Carregando…</p>
      <p v-if="erro" role="alert">
        {{ erro }}
        <button type="button" @click="versoes.length ? comparar(0) : carregar()">
          Tentar novamente
        </button>
      </p>
      <p v-if="!carregando && !erro && disponiveis.length < 2">
        Ainda não há duas versões publicadas deste indicador para comparar.
      </p>
      <template v-if="resultado">
        <section class="pg-bloco">
          <h2>Resumo</h2>
          <dl class="resumo">
            <div v-for="(nome, chave) in resumoCampos" :key="chave">
              <dt>{{ nome }}</dt>
              <dd>{{ numero(resultado.resumo[chave]) }}</dd>
            </div>
          </dl>
        </section>
        <section class="pg-bloco">
          <h2>Motivos da mudança</h2>
          <p v-for="motivo in resultado.motivos" :key="motivo">{{ rotulos[motivo] ?? motivo }}</p>
          <h3>Regra</h3>
          <p>{{ resultado.regra?.mudou ? 'Alterada' : 'Sem alteração' }}</p>
          <h3>Parâmetros</h3>
          <p v-for="p in resultado.parametros" :key="p.chave">{{ p.chave }}: {{ p.valorA ?? 'Ausente' }} → {{ p.valorB ?? 'Ausente' }} {{ p.unidade }} ({{ rotulos[p.situacao] ?? p.situacao }})</p>
          <h3>Dados de origem</h3>
          <article v-for="i in resultado.insumos" :key="i.papel">
            <h4>{{ i.papel }} — {{ rotulos[i.situacao] ?? i.situacao }}</h4>
            <p>A: {{ i.arquivoA ?? 'Ausente' }} · {{ i.rodadaA }} · {{ i.camadaA }} · {{ i.feicoesA }}</p>
            <p class="hash">{{ i.hashArquivoA }}</p>
            <p>B: {{ i.arquivoB ?? 'Ausente' }} · {{ i.rodadaB }} · {{ i.camadaB }} · {{ i.feicoesB }}</p>
            <p class="hash">{{ i.hashArquivoB }}</p>
          </article>
        </section>
        <section class="versoes-detalhes">
          <article v-for="lado in ['a', 'b']" :key="lado" class="pg-bloco">
            <h2>Versão {{ lado.toUpperCase() }} · ID {{ resultado[lado].id }}</h2>
            <dl>
              <template v-for="(nome, campo) in { indicador: 'Indicador', competencia: 'Competência', situacao: 'Situação', publicadaEm: 'Publicação', hash: 'Hash', regraId: 'ID da regra', regraVersao: 'Versão da regra', registros: 'Registros' }" :key="campo">
                <dt>{{ nome }}</dt><dd>{{ resultado[lado][campo] ?? 'Não informado' }}</dd>
              </template>
            </dl>
            <p>{{ lado === 'a' ? resultado.regra?.descricaoA : resultado.regra?.descricaoB }}</p>
          </article>
        </section>
        <section class="pg-bloco">
          <h2>Comparação por imóvel</h2>
          <p>{{ resultado.imoveis.totalItens }} imóveis encontrados</p>
          <div class="tabela-rolagem">
            <table>
              <thead>
                <tr>
                  <th>CAR / imóvel</th>
                  <th>Situação</th>
                  <th>A</th>
                  <th>B</th>
                  <th>Diferença B − A</th>
                  
                </tr>
              </thead>
              <tbody>
                <tr v-for="imovel in resultado.imoveis.itens" :key="imovel.identificador">
                  <td>{{ imovel.identificador }}</td>
                  <td>{{ rotulos[imovel.situacao] ?? imovel.situacao }}</td>
                  <td>Área: {{ numero(imovel.valorHaA, 'ha') }}<br />Percentual: {{ numero(imovel.valorPctA, '%') }}<br />Ocorrências: {{ numero(imovel.ocorrenciasA) }}</td>
                  <td>Área: {{ numero(imovel.valorHaB, 'ha') }}<br />Percentual: {{ numero(imovel.valorPctB, '%') }}<br />Ocorrências: {{ numero(imovel.ocorrenciasB) }}</td>
                  <td>Área: {{ numero(imovel.deltaHa, 'ha') }}<br />Percentual: {{ numero(imovel.deltaPct, 'p.p.') }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-if="!resultado.imoveis.itens.length">Nenhum imóvel encontrado para este filtro.</p>
          <nav class="paginacao" aria-label="Páginas da comparação">
            <button
              :disabled="carregando || resultado.imoveis.primeira"
              @click="comparar(resultado.imoveis.pagina - 1)"
            >
              Anterior</button
            ><span
              >Página {{ resultado.imoveis.pagina + 1 }} de
              {{ resultado.imoveis.totalPaginas || 1 }}</span
            ><button
              :disabled="carregando || resultado.imoveis.ultima"
              @click="comparar(resultado.imoveis.pagina + 1)"
            >
              Próxima
            </button>
          </nav>
        </section>
      </template>
    </main>
  </div>
</template>

<style scoped src="../assets/css/comparar-versoes.css"></style>
<style scoped>
.versoes-detalhes {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}
.resumo,
.paginacao {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
}
dd {
  margin: 4px 0 14px;
  overflow-wrap: anywhere;
}
dt {
  font-weight: 600;
}
.hash {
  overflow-wrap: anywhere;
}
.tabela-rolagem {
  overflow-x: auto;
}
table {
  width: 100%;
  border-collapse: collapse;
}
th,
td {
  text-align: left;
  padding: 12px;
  border-bottom: 1px solid var(--cor-borda);
  vertical-align: top;
  min-width: 140px;
}
button {
  padding: 9px 14px;
  border: 1px solid var(--cor-borda);
  border-radius: 8px;
  background: var(--cor-painel);
  color: var(--cor-texto);
  cursor: pointer;
}
button:disabled {
  opacity: 0.5;
  cursor: default;
}
@media (max-width: 760px) {
  .versoes-detalhes {
    grid-template-columns: 1fr;
  }
}
</style>
