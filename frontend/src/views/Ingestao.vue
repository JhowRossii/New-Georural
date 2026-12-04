
<script setup>
import {
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from 'vue'

import BarraNavegacao from '../components/BarraNavegacao.vue'
import FormularioEntradaDados from '../components/FormularioEntradaDados.vue'
import { RouterLink } from 'vue-router'
import ToastMensagem from '../components/ToastMensagem.vue'

import {
  criarControleIngestao,
} from '../services/ingestaoControleService'

defineOptions({ name: 'IngestaoPagina' })

const metodo = ref('upload')
const controle = criarControleIngestao()

const {
  fontes,
  conjuntos,
  carregando,
  falhou,
  mensagem,
  tipoMensagem,
  configuracao,
  resultado,
  fonteConfigurada,
  conjuntoConfigurado,
  chaveFormulario,
} = controle

const resultadosUpload = () => {
  if (!Array.isArray(resultado.value)) return []

  return resultado.value
}

const totalAceitos = () =>
  resultadosUpload().filter(item => item.aceito).length

const totalRecusados = () =>
  resultadosUpload().filter(item => !item.aceito && item.situacao !== 'DUPLICADO').length

const totalDuplicados = () => resultadosUpload().filter(item => item.situacao === 'DUPLICADO').length

watch(metodo, controle.limparResultado)

onMounted(controle.carregar)
onBeforeUnmount(controle.destruir)
</script>

<template>
  <div class="ingestao-layout">
    <BarraNavegacao />

    <main class="ingestao-pagina">
      <header class="ingestao-cabecalho">
        <h1>Ingestão de fontes</h1>

        <p>
          Configure a entrada dos dados e selecione
          o conjunto de destino no GeoDataLake.
        </p>
      </header>

      <nav class="ingestao-metodos" aria-label="Métodos de entrada">
        <div class="ingestao-metodo ingestao-metodo--ativo"><strong>↑ Upload manual</strong><span>Envie arquivos para a zona bruta</span></div>
        <RouterLink class="ingestao-metodo" :to="{ name: 'ColetaPorApi' }"><strong>Coleta por API →</strong><span>Consulte fontes e colete dados externos</span></RouterLink>
        <RouterLink class="ingestao-metodo" :to="{ name: 'Cadastros' }"><strong>Catálogo de dados →</strong><span>Gerencie fontes e conjuntos</span></RouterLink>
      </nav>
      <p v-if="falhou" class="ingestao-alerta" role="alert">Não foi possível carregar o catálogo. Verifique a conexão e tente novamente.</p>

      <button
        v-if="falhou"
        type="button"
        class="ingestao-tentar"
        :disabled="carregando"
        @click="controle.carregar"
      >
        Tentar carregar fontes e conjuntos novamente
      </button>

      <FormularioEntradaDados
        :key="chaveFormulario"
        v-model:metodo="metodo"
        :fontes="fontes"
        :conjuntos="conjuntos"
        :carregando="carregando"
        @configurar="controle.receberConfiguracao"
        @api-consultada="controle.receberConsultaApi"
        @api-selecionada="controle.receberSelecaoApi"
        @erro="controle.exibirErro"
      />

      <section
        v-if="configuracao && resultado"
        class="ingestao-resumo"
        aria-labelledby="ingestao-resumo-titulo"
        role="status"
      >
        <h2 id="ingestao-resumo-titulo">
          Resultado do recebimento
        </h2>

        <template v-if="configuracao.metodo === 'upload'">
          <p>
            {{ totalAceitos() }} arquivo(s) recebido(s) e
            {{ totalDuplicados() }} duplicado(s) e {{ totalRecusados() }} recusado(s).
          </p>

          <dl>
            <div>
              <dt>Método de entrada</dt>
              <dd>Upload</dd>
            </div>

            <div>
              <dt>Fonte</dt>
              <dd>{{ fonteConfigurada?.nome }}</dd>
            </div>

            <div>
              <dt>Conjunto</dt>
              <dd>{{ conjuntoConfigurado?.nome }}</dd>
            </div>

            <div>
              <dt>Competência</dt><dd>{{ configuracao.competencia }}</dd>
            </div>
            <div>
              <dt>Total de arquivos</dt>
              <dd>{{ configuracao.arquivos?.length || 0 }}</dd>
            </div>
          </dl>

          <div class="ingestao-arquivos-resultado">
            <h3>Arquivos enviados</h3>

            <ul>
              <li
                v-for="(item, indice) in resultado"
                :key="item.arquivoId ?? indice"
              >
                <span>
                  {{ item.nomeArquivo || configuracao.arquivos?.[indice]?.name || 'Arquivo sem nome' }}
                  <RouterLink v-if="item.arquivoId || item.arquivoExistenteId" :to="{ name: 'DetalheArquivoRecebido', params: { id: item.arquivoId || item.arquivoExistenteId } }">Arquivo #{{ item.arquivoId || item.arquivoExistenteId }} →</RouterLink>
                </span>

                <span
                  :class="item.aceito
                    ? 'ingestao-status-aceito'
                    : 'ingestao-status-recusado'"
                >
                  {{ item.situacao }} — {{ item.motivo }}
                </span>
              </li>
            </ul>
          </div>
        </template>


      </section>
    </main>

    <ToastMensagem
      v-if="mensagem"
      :mensagem="mensagem"
      :tipo="tipoMensagem"
      :duracao="tipoMensagem === 'sucesso' ? 6000 : 0"
      @fechar="controle.fecharMensagem"
    />
  </div>
</template>

<style scoped src="../assets/css/ingestao-fontes.css"></style>
