<script setup>
import { computed, onMounted, ref } from 'vue'
import BarraNavegacao from '../components/BarraNavegacao.vue'
import { coletaService, mensagemErroColeta } from '../services/coletaService'

defineOptions({ name: 'ColetaPorApi' })

const conjuntos = ref([])
const selecionado = ref(null)
const fonteId = ref('')
const fontes = computed(() => [...new Map(conjuntos.value.map(c => [String(c.fonteId), { id: String(c.fonteId), nome: c.fonteNome || c.fonteSigla }])).values()])
const conjuntosDaFonte = computed(() => conjuntos.value.filter(c => String(c.fonteId) === fonteId.value))
function mudarFonte() {
  selecionado.value = null
  teste.value = null
  resultado.value = null
  erro.value = ''
}
function mudarConjunto(evento) {
  escolher(conjuntosDaFonte.value.find(c => String(c.id) === evento.target.value) ?? null)
}
const competencia = ref('')

const carregando = ref(false)
const testando = ref(false)
const coletando = ref(false)

const erro = ref('')
const teste = ref(null)
const resultado = ref(null)

async function carregar() {
  carregando.value = true
  erro.value = ''

  try {
    conjuntos.value = await coletaService.conjuntos()
    selecionado.value = conjuntos.value.find(c => c.id === selecionado.value?.id) ?? null
    if (!fontes.value.some(f => f.id === fonteId.value)) fonteId.value = ''
    teste.value = null
    resultado.value = null
  } catch (e) {
    erro.value = mensagemErroColeta(e)
  } finally {
    carregando.value = false
  }
}

function escolher(conjunto) {
  if (testando.value || coletando.value || carregando.value) return
  selecionado.value = conjunto
  if (conjunto) fonteId.value = String(conjunto.fonteId)
  teste.value = null
  resultado.value = null
  erro.value = ''
}

async function testar() {
  if (!selecionado.value || testando.value || coletando.value || carregando.value) return

  testando.value = true
  erro.value = ''
  teste.value = null

  try {
    teste.value = await coletaService.testar(selecionado.value)
  } catch (e) {
    erro.value = mensagemErroColeta(e)
  } finally {
    testando.value = false
  }
}

async function coletar() {
  if (!selecionado.value || coletando.value || testando.value || carregando.value) return

  coletando.value = true
  erro.value = ''
  resultado.value = null

  try {
    resultado.value = await coletaService.coletar(selecionado.value.id, false, competencia.value)
  } catch (e) {
    erro.value = mensagemErroColeta(e)
  } finally {
    coletando.value = false
  }
}

onMounted(carregar)
</script>

<template>
  <div class="pg-layout">
    <BarraNavegacao />

    <main class="pg-pagina">
      <header class="pg-cabecalho">
        <h1>Coleta por API</h1>
        <p>Consulte as fontes configuradas, teste a conexão e colete dados para a zona bruta.</p>
      </header>

      <p v-if="erro" class="pg-bloco col-erro" role="alert">
        {{ erro }}
        <button type="button" class="pg-botao"  :disabled="carregando || testando || coletando" @click="carregar">Atualizar conjuntos</button>
      </p>

      <p v-if="carregando" class="pg-bloco">Carregando conjuntos...</p>

      <p v-else-if="!conjuntos.length && !erro" class="pg-bloco">
        Nenhum conjunto está configurado para entrada por API. Em Cadastros, defina a forma de
        entrada como API ou Ambos e informe o endereço da fonte.
      </p>

      <section v-if="conjuntos.length" class="pg-bloco col-selecao">
        <div class="pg-bloco-topo"><h2>Configurar entrada de dados</h2></div>
        <div class="col-campos">
          <label>Fonte de dados<select v-model="fonteId" :disabled="carregando || testando || coletando" @change="mudarFonte"><option value="">Selecione uma fonte</option><option v-for="f in fontes" :key="f.id" :value="f.id">{{ f.nome }}</option></select></label>
          <label>Conjunto de dados<select :value="selecionado?.id ?? ''" :disabled="!fonteId || carregando || testando || coletando" @change="mudarConjunto"><option value="">Selecione um conjunto</option><option v-for="c in conjuntosDaFonte" :key="c.id" :value="c.id">{{ c.nome }}</option></select></label>
        </div>
        <p class="col-ajuda">Destino: zona bruta do GeoDataLake.</p>
      </section>
      <section v-if="selecionado" class="pg-bloco col-configuracao">
        <div class="pg-bloco-topo">
          <div><span class="col-legenda">CONJUNTO SELECIONADO</span><h2>{{ selecionado.nome }}</h2></div>
        </div>

        <div class="consulta-api">
          <h3>Consultar disponibilidade</h3>
          <p class="consulta-api-descricao">Teste a conexão com o endereço cadastrado antes de importar os dados do conjunto.</p>
          <p class="col-url">{{ selecionado.apiEndpoint || 'Endereço não informado' }}</p>
          <button type="button" class="consulta-api-botao" :disabled="testando || coletando || !selecionado.apiEndpoint" @click="testar">{{ testando ? 'Consultando API...' : 'Testar endereço' }}</button>
        </div>
        <div class="col-acoes">
          <label class="col-opcao">
            Competência (opcional)
            <input v-model="competencia" type="month" :disabled="coletando || testando" />
          </label>


          <p class="col-ajuda">O arquivo será guardado na zona bruta. Inicie o processamento na tela Processar dados.</p>

          <button
            type="button"
            class="pg-botao pg-botao--principal"
            :disabled="coletando || testando || !selecionado.apiEndpoint"
            @click="coletar"
          >
            {{ coletando ? 'Coletando...' : 'Importar dados do conjunto' }}
          </button>
        </div>

        <h3 v-if="teste" class="col-resultado">Teste de conexão</h3>
        <table v-if="teste" class="pg-tabela col-detalhes">
          <tbody>
            <tr>
              <td>Resposta do endereço</td>
              <td class="num">
                <span class="pg-selo" :class="teste.respondeu !== true ? 'pg-selo--erro' : 'pg-selo--sucesso'">
                  {{ teste.respondeu !== true ? 'Falhou' : 'Respondeu' }}
                </span>
              </td>
            </tr>
            <tr v-if="teste.status != null">
              <td>Código HTTP</td>
              <td class="num pg-mono">{{ teste.status }}</td>
            </tr>
            <tr v-if="teste.tipoDeConteudo">
              <td>Tipo de conteúdo</td>
              <td class="num pg-mono">{{ teste.tipoDeConteudo }}</td>
            </tr>
            <tr v-if="teste.mensagem">
              <td>Detalhe</td>
              <td class="num">{{ teste.mensagem }}</td>
            </tr>
          </tbody>
        </table>

        <h3 v-if="resultado" class="col-resultado">Resultado da coleta</h3>
        <p v-if="resultado?.envio?.situacao === 'ACEITO'" class="col-ajuda">Arquivo recebido na zona bruta. <RouterLink :to="{ name: 'ProcessarDados' }">Ir para Processar dados</RouterLink>.</p>
        <p v-else-if="resultado?.envio?.situacao === 'DUPLICADO'" class="col-ajuda">O arquivo já existe no acervo. <RouterLink :to="{ name: 'ProcessarDados' }">Consultar processamento</RouterLink>.</p>
        <table v-if="resultado" class="pg-tabela col-detalhes">
          <tbody>
            <tr>
              <td>Arquivo retornado</td>
              <td class="num"><strong>{{ resultado.nomeArquivo ?? resultado.nome ?? '—' }}</strong></td>
            </tr>
            <tr v-if="resultado.envio?.arquivoId != null">
              <td>Identificador</td>
              <td class="num">#{{ resultado.envio?.arquivoId }}</td>
            </tr>
            <tr v-if="resultado.envio?.arquivoExistenteId != null">
              <td>Arquivo existente</td>
              <td class="num">#{{ resultado.envio.arquivoExistenteId }}</td>
            </tr>
            <tr v-if="resultado.envio?.situacao">
              <td>Desfecho</td>
              <td class="num">
                <span class="pg-selo">{{ resultado.envio?.situacao }}</span>
              </td>
            </tr>
            <tr v-if="resultado.bytesBaixados != null">
              <td>Bytes baixados</td>
              <td class="num">{{ Number(resultado.bytesBaixados).toLocaleString('pt-BR') }} bytes</td>
            </tr>
            <tr v-if="resultado.envio?.hash">
              <td>Hash</td>
              <td class="num pg-mono">{{ resultado.envio?.hash }}</td>
            </tr>
            <tr v-if="resultado.processamento?.rodada">
              <td>Rodada aberta</td>
              <td class="num pg-mono">{{ resultado.processamento?.rodada }}</td>
            </tr>
            <tr v-if="resultado.processamento">
              <td>Processamento</td>
              <td class="num">{{ resultado.processamento.situacao }} — {{ resultado.processamento.mensagem }}</td>
            </tr>
            <tr v-if="resultado.processamento?.parouEm">
              <td>Etapa de parada</td>
              <td class="num">{{ resultado.processamento.parouEm }}</td>
            </tr>
            <tr v-if="resultado.envio?.motivo">
              <td>Motivo</td>
              <td class="num">{{ resultado.envio?.motivo }}</td>
            </tr>
          </tbody>
        </table>
      </section>
      <section v-if="conjuntos.length" class="pg-bloco col-lista">
        <div class="pg-bloco-topo">
          <h2>Conjuntos com entrada por API</h2>
          <span>{{ conjuntos.length }}</span>
        </div>

        <div class="pg-rolagem">
          <table class="pg-tabela">
            <thead>
              <tr>
                <th>Conjunto</th>
                <th>Fonte</th>
                <th>Endereço</th>
                <th>Formato</th>
                <th>Entrada</th>
              </tr>
            </thead>

            <tbody>
              <tr
                v-for="c in conjuntos"
                :key="c.id"
                tabindex="0"
                role="button"
                :class="{ 'pg-linha--ativa': selecionado?.id === c.id }"
                @click="escolher(c)"
                @keydown.enter="escolher(c)"
                @keydown.space.prevent="escolher(c)"
              >
                <td><strong>{{ c.nome }}</strong></td>
                <td>{{ c.fonteNome ?? c.fonteSigla ?? '—' }}</td>
                <td class="pg-mono col-url">{{ c.apiEndpoint || 'Não informado' }}</td>
                <td>{{ c.apiFormato || '—' }}</td>
                <td><span class="pg-selo">{{ c.formaEntrada }}</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

    </main>
  </div>
</template>

<style scoped src="../assets/css/coleta-por-api.css"></style>
