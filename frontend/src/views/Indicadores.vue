<script setup>
import { onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import BarraNavegacao from '../components/BarraNavegacao.vue'
import GraficoDistribuicao from '../components/GraficoDistribuicao.vue'
import { criarControleConsultaIndicadores } from '../services/consultaIndicadoresControleService'

// US#18 - indicadores por imovel.
//
// Tres coisas mudaram em relacao a versao anterior desta tela:
//
// 1. A rosca de composicao por situacao saiu. A API nova nao devolve
//    conformidade por imovel, entao o grafico desenhava vazio.
// 2. A coluna "Situacao" virou parte da coluna Versao. O que o backend
//    devolve ali e o estado da VERSAO (VIGENTE, RASCUNHO), e numa coluna
//    chamada "Situacao" qualquer um le como se fosse o estado do imovel.
// 3. Valor e hectares viraram colunas separadas. Antes era pct ?? ha na
//    mesma coluna, trocando de unidade de linha para linha.

defineOptions({ name: 'ConsultaIndicadores' })

const router = useRouter()
const controle = criarControleConsultaIndicadores()

const {
  indicador,
  versao,
  municipio,
  busca,
  catalogo,
  itens,
  series,
  paginaAtual,
  totalResultados,
  totalPaginas,
  carregando,
  carregandoOpcoes,
  erro,
  erroGraficos,
  erroOpcoes,
  metaAtual,
  opcoesVersoes,
  imovelSelecionado,
  carregarOpcoesFiltros,
  buscarIndicadores,
  aplicarFiltros,
  trocarIndicador,
  abrirModal,
  fecharModal,
} = controle

const fmt = (v) => Number(v ?? 0).toLocaleString('pt-BR')

async function irParaMapaImovel(item) {
  fecharModal()
  await router.push(item.mapa)
}

onMounted(carregarOpcoesFiltros)
onBeforeUnmount(controle.destruir)
</script>

<template>
  <div class="pg-layout">
    <BarraNavegacao />

    <main class="pg-pagina">
      <header class="pg-cabecalho">
        <h1>Indicadores por imóvel</h1>
      </header>

      <section class="pg-filtros" aria-label="Filtros dos indicadores">
        <label class="pg-campo">
          <span>Indicador</span>
          <select
            v-model="indicador"
            :disabled="carregandoOpcoes || !catalogo.length"
            @change="trocarIndicador"
          >
            <option v-for="opcao in catalogo" :key="opcao.sigla" :value="opcao.sigla">
              {{ opcao.rotulo }}
            </option>
          </select>
        </label>

        <label class="pg-campo">
          <span>Versão</span>
          <select v-model="versao" :disabled="carregandoOpcoes || !!erroOpcoes">
            <option value="">Versão vigente</option>
            <option v-for="v in opcoesVersoes" :key="v.id" :value="v.id">
              {{ v.rotulo }}
            </option>
          </select>
        </label>

        <label class="pg-campo">
          <span>Município</span>
          <input
            v-model="municipio"
            type="search"
            placeholder="Nome ou parte do município"
            @keyup.enter="aplicarFiltros"
          />
        </label>

        <label class="pg-campo pg-campo--largo">
          <span>Código CAR do imóvel</span>
          <input
            v-model="busca"
            type="search"
            placeholder="Código CAR ou parte dele"
            @keyup.enter="aplicarFiltros"
          />
        </label>

        <button
          type="button"
          class="pg-botao"
          :disabled="carregando || carregandoOpcoes || !indicador"
          @click="aplicarFiltros"
        >
          {{ carregando ? 'Buscando...' : 'Aplicar' }}
        </button>
      </section>

      <p v-if="erroOpcoes" class="pg-bloco" role="alert">
        {{ erroOpcoes }}
        <button type="button" class="pg-botao" @click="carregarOpcoesFiltros">
          Tentar novamente
        </button>
      </p>

      <p v-if="erro" class="pg-bloco" role="alert">
        {{ erro }}
        <button type="button" class="pg-botao" @click="carregarOpcoesFiltros">
          Tentar novamente
        </button>
      </p>

      <p v-if="!carregandoOpcoes && !erro && !catalogo.length" class="pg-bloco">
        Nenhum indicador disponível no catálogo.
      </p>

      <div v-if="series && !carregando" class="ind-grafico">
        <GraficoDistribuicao
          :titulo="series.titulo"
          :faixas="series.faixas"
          :valores="series.valores"
        />
      </div>

      <p v-if="erroGraficos" class="ind-grafico-erro">
        O gráfico não pôde ser montado: {{ erroGraficos }}
      </p>

      <section class="pg-bloco">
        <div class="pg-bloco-topo">
          <h2>Resultados</h2>
          <span>
            {{ fmt(totalResultados) }}
            {{ totalResultados === 1 ? 'imóvel' : 'imóveis' }} neste filtro
          </span>
        </div>

        <div class="pg-rolagem">
          <table class="pg-tabela">
            <thead>
              <tr>
                <th>Imóvel (CAR)</th>
                <th>Município</th>
                <th>Indicador</th>
                <th class="num">Valor</th>
                <th class="num">Hectares</th>
                <th>Versão</th>
              </tr>
            </thead>

            <tbody>
              <tr v-if="carregando || carregandoOpcoes">
                <td colspan="6" class="pg-vazio">Carregando resultados...</td>
              </tr>

              <template v-else-if="itens.length">
                <tr
                  v-for="item in itens"
                  :key="item.id"
                  tabindex="0"
                  role="button"
                  @click="abrirModal(item)"
                  @keydown.enter="abrirModal(item)"
                  @keydown.space.prevent="abrirModal(item)"
                >
                  <td class="pg-mono">{{ item.car }}</td>
                  <td>{{ item.municipio }}</td>
                  <td>{{ item.indicador }}</td>
                  <td class="num">{{ item.pctTexto }}</td>
                  <td class="num">{{ item.hectaresTexto }}</td>
                  <td>
                    <span class="ind-versao">#{{ item.versao }}</span>
                    <span class="pg-selo" :class="`pg-selo--${item.situacaoApresentada.classe}`">
                      {{ item.situacaoApresentada.texto }}
                    </span>
                  </td>
                </tr>
              </template>

              <tr v-else-if="!erro">
                <td colspan="6" class="pg-vazio">Nenhum imóvel neste filtro.</td>
              </tr>
            </tbody>
          </table>
        </div>

        <footer class="pg-rodape">
          <span>Página {{ totalPaginas ? paginaAtual : 0 }} de {{ totalPaginas }}</span>

          <span>
            <button
              type="button"
              class="pg-botao"
              :disabled="paginaAtual <= 1 || carregando"
              @click="buscarIndicadores(paginaAtual - 1)"
            >
              Anteriores
            </button>

            <button
              type="button"
              class="pg-botao"
              :disabled="paginaAtual >= totalPaginas || carregando"
              @click="buscarIndicadores(paginaAtual + 1)"
            >
              Próximos
            </button>
          </span>
        </footer>
      </section>
    </main>

    <div
      v-if="imovelSelecionado"
      class="pg-modal"
      role="dialog"
      aria-modal="true"
      @click.self="fecharModal"
    >
      <div class="pg-modal-caixa" style="width: min(38rem, 100%)">
        <header>
          <div>
            <h2>Imóvel {{ imovelSelecionado.car }}</h2>
            <p>{{ imovelSelecionado.municipio }}</p>
          </div>

          <button type="button" class="pg-botao" @click="fecharModal">Fechar</button>
        </header>

        <table class="pg-tabela">
          <tbody>
            <tr>
              <td>{{ metaAtual.rotulo }}</td>
              <td class="num">
                <strong>{{ imovelSelecionado.pctTexto }}</strong>
              </td>
            </tr>
            <tr>
              <td>Área do indicador</td>
              <td class="num">{{ imovelSelecionado.hectaresTexto }}</td>
            </tr>
            <tr>
              <td>Área de referência do imóvel</td>
              <td class="num">{{ imovelSelecionado.areaBaseTexto }}</td>
            </tr>
            <tr>
              <td>Ocorrências somadas</td>
              <td class="num">{{ fmt(imovelSelecionado.ocorrencias) }}</td>
            </tr>
            <tr>
              <td>Competência</td>
              <td class="num">{{ imovelSelecionado.competencia || 'Não informada' }}</td>
            </tr>
            <tr>
              <td>Versão do resultado</td>
              <td class="num">
                #{{ imovelSelecionado.versao }}
                <span
                  class="pg-selo"
                  :class="`pg-selo--${imovelSelecionado.situacaoApresentada.classe}`"
                >
                  {{ imovelSelecionado.situacaoApresentada.texto }}
                </span>
              </td>
            </tr>
            <tr>
              <td>Regra de cálculo aplicada</td>
              <td class="num">{{ imovelSelecionado.regraVersao || 'Não informada' }}</td>
            </tr>
          </tbody>
        </table>

        <div class="pg-modal-rodape">
          <span></span>
          <button
            type="button"
            class="pg-botao pg-botao--principal"
            @click="irParaMapaImovel(imovelSelecionado)"
          >
            Ver no mapa do imóvel
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import '../assets/css/resultados-indicadores.css';

.ind-grafico {
  display: block;
  width: 100%;
}

.ind-grafico > * {
  width: 100%;
}

.ind-grafico-erro {
  font-size: 0.85rem;
  opacity: 0.7;
  margin: 0 0 12px;
}

.ind-versao {
  margin-right: 8px;
}
</style>