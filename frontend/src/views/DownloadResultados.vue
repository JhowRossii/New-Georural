<script setup>
import { computed, onMounted, ref } from 'vue'
import BarraNavegacao from '../components/BarraNavegacao.vue'
import {
  exportacaoService,
  mensagemErroExportacao,
  FORMATOS,
  SEPARADORES,
} from '../services/exportacaoService'

defineOptions({ name: 'DownloadResultados' })

const versoes = ref([])
const selecionada = ref('')
const formato = ref('CSV')
const separador = ref(',')

const carregando = ref(false)
const baixando = ref(false)
const erro = ref('')
const aviso = ref('')

const versaoAtual = computed(() =>
  versoes.value.find((v) => String(v.id) === String(selecionada.value)) ?? null,
)

const formatoAtual = computed(() => FORMATOS.find((f) => f.id === formato.value) ?? FORMATOS[0])

function fmtData(valor) {
  if (!valor) return 'Não informada'
  const data = new Date(valor)
  return Number.isNaN(data.getTime()) ? String(valor) : data.toLocaleString('pt-BR')
}

function fmtTamanho(bytes) {
  if (!bytes) return ''
  const unidades = ['B', 'KB', 'MB', 'GB']
  let n = bytes
  let i = 0
  while (n >= 1024 && i < unidades.length - 1) {
    n /= 1024
    i += 1
  }
  return `${n.toLocaleString('pt-BR', { maximumFractionDigits: 1 })} ${unidades[i]}`
}

async function carregar() {
  carregando.value = true
  erro.value = ''

  try {
    versoes.value = await exportacaoService.listarPublicadas()
    if (!selecionada.value && versoes.value.length) selecionada.value = String(versoes.value[0].id)
  } catch (e) {
    erro.value = mensagemErroExportacao(e)
  } finally {
    carregando.value = false
  }
}

async function baixar() {
  if (!selecionada.value || baixando.value) return

  baixando.value = true
  erro.value = ''
  aviso.value = ''

  try {
    const arquivo = await exportacaoService.baixar(selecionada.value, formato.value, separador.value)

    const url = URL.createObjectURL(arquivo.conteudo)
    const link = document.createElement('a')

    try {
      link.href = url
      link.download = arquivo.nome
      document.body.appendChild(link)
      link.click()
    } finally {
      link.remove()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    }

    aviso.value = `${arquivo.nome} baixado${arquivo.bytes ? ` · ${fmtTamanho(arquivo.bytes)}` : ''}.`
  } catch (e) {
    erro.value = mensagemErroExportacao(e)
  } finally {
    baixando.value = false
  }
}

onMounted(carregar)
</script>

<template>
  <div class="pg-layout">
    <BarraNavegacao />

    <main class="pg-pagina">
      <header class="pg-cabecalho">
        <h1>Baixar resultados</h1>
      </header>

      <section class="pg-filtros" aria-label="Escolha da versão e do formato">
        <label class="pg-campo pg-campo--largo">
          <span>Versão publicada</span>
          <select v-model="selecionada" :disabled="carregando || !versoes.length">
            <option v-for="v in versoes" :key="v.id" :value="String(v.id)">
              #{{ v.id }} · {{ v.indicador }} · {{ v.competencia }} · {{ v.situacao }}
            </option>
          </select>
        </label>

        <label class="pg-campo">
          <span>Formato</span>
          <select v-model="formato">
            <option v-for="f in FORMATOS" :key="f.id" :value="f.id">{{ f.rotulo }}</option>
          </select>
        </label>

        <label v-if="formato === 'CSV'" class="pg-campo">
          <span>Separador</span>
          <select v-model="separador">
            <option v-for="s in SEPARADORES" :key="s.id" :value="s.id">{{ s.rotulo }}</option>
          </select>
        </label>

        <button
          type="button"
          class="pg-botao pg-botao--principal"
          :disabled="!selecionada || baixando || carregando"
          @click="baixar"
        >
          {{ baixando ? 'Baixando...' : 'Baixar' }}
        </button>
      </section>

      <p v-if="erro" class="pg-bloco" role="alert">
        {{ erro }}
        <button type="button" class="pg-botao" @click="carregar">Tentar novamente</button>
      </p>

      <p v-if="aviso" class="pg-bloco" role="status">{{ aviso }}</p>

      <p v-if="carregando" class="pg-bloco">Carregando versões publicadas...</p>

      <p v-else-if="!versoes.length && !erro" class="pg-bloco">
        Nenhuma versão publicada ainda. Publique uma versão na conferência de resultados
        para poder baixá-la aqui.
      </p>

      <section v-if="versaoAtual" class="pg-bloco">
        <div class="pg-bloco-topo">
          <h2>Versão #{{ versaoAtual.id }}</h2>
          <span class="pg-selo pg-selo--sucesso">{{ versaoAtual.situacao }}</span>
        </div>

        <table class="pg-tabela">
          <tbody>
            <tr>
              <td>Indicador</td>
              <td class="num"><strong>{{ versaoAtual.indicador }}</strong></td>
            </tr>
            <tr>
              <td>Competência</td>
              <td class="num">{{ versaoAtual.competencia || 'Não informada' }}</td>
            </tr>
            <tr>
              <td>Publicada em</td>
              <td class="num">{{ fmtData(versaoAtual.dataPublicacao) }}</td>
            </tr>
            <tr>
              <td>Registros</td>
              <td class="num">
                {{ (versaoAtual.registros ?? 0).toLocaleString('pt-BR') }}
              </td>
            </tr>
            <tr v-if="versaoAtual.hash">
              <td>Hash da versão</td>
              <td class="num pg-mono">{{ versaoAtual.hash }}</td>
            </tr>
            <tr>
              <td>O que você vai receber</td>
              <td class="num">{{ formatoAtual.ajuda }}</td>
            </tr>
          </tbody>
        </table>
      </section>
    </main>
  </div>
</template>