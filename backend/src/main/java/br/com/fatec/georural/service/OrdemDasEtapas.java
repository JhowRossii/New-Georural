package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.EtapaExecucao;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.EtapaExecucaoRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

// US#10: "para que todo dado siga sempre o mesmo caminho".
//
// Ate aqui nada obrigava a ordem, e a rodada georural-c24-a25 foi
// TRATADA sem nunca ter sido VALIDADA. Com o Airflow a DAG encadeia,
// mas a rota existe e tem que se defender sozinha -- rede de seguranca
// com caminho por fora nao e rede de seguranca.
//
// A regra mora no choke point: o Rodadas.iniciar, por onde TODA etapa
// passa. Nao no controller, nao na DAG.
@Component
public class OrdemDasEtapas {

    private final EtapaExecucaoRepository etapas;

    public OrdemDasEtapas(EtapaExecucaoRepository etapas) {
        this.etapas = etapas;
    }

    static boolean validacaoApta(EtapaExecucao etapa) {
        if (!etapa.getSituacao().deixaSeguir() || etapa.getResultado() == null) {
            return false;
        }
        try {
            var resultado = tools.jackson.databind.json.JsonMapper.builder().build()
                    .readTree(etapa.getResultado());
            return resultado.path("aptoParaTratamento").asBoolean(false)
                    && resultado.path("versaoSelecao").asInt(0) == 2;
        } catch (RuntimeException falha) {
            return false;
        }
    }

    private EtapaExecucao exigirConcluida(Long id, String rodada, Etapa nome) {
        var tentativa = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(id, nome)
                .orElseThrow(() -> new RegraDeNegocioException("Etapa " + nome + " ausente na rodada " + rodada));
        if (!tentativa.getSituacao().deixaSeguir()
                || (nome == Etapa.VALIDACAO && !validacaoApta(tentativa))) {
            throw new RegraDeNegocioException("Etapa " + nome + " sem aprovacao valida na rodada " + rodada);
        }
        return tentativa;
    }

    static Long versao(EtapaExecucao etapa) {
        try {
            var valor = tools.jackson.databind.json.JsonMapper.builder().build()
                    .readTree(etapa.getResultado()).path("versaoId");
            long id = valor.asLong(0);
            return id > 0 ? id : null;
        } catch (RuntimeException falha) { return null; }
    }

    static boolean qualidadeAprovada(EtapaExecucao etapa) {
        try {
            return etapa.getSituacao() == SituacaoEtapa.CONCLUIDA
                    && tools.jackson.databind.json.JsonMapper.builder().build()
                    .readTree(etapa.getResultado()).path("aprovada").asBoolean(false);
        } catch (RuntimeException falha) { return false; }
    }

    public void exigirPredecessora(Long execucaoId, String rodada, Etapa etapa) {
        EtapaExecucao anterior = null;
        for (Etapa nome : Etapa.values()) {
            if (nome == etapa) break;
            var atual = exigirConcluida(execucaoId, rodada, nome);
            if (anterior != null && (anterior.getEncerradaEm() == null || atual.getIniciadaEm() == null
                    || atual.getIniciadaEm().isBefore(anterior.getEncerradaEm()))) {
                throw new RegraDeNegocioException("Etapa " + nome + " anterior a ultima conclusao de " + anterior.getNome() + ". Reexecute na ordem.");
            }
            if (nome == Etapa.QUALIDADE && (!qualidadeAprovada(atual) || versao(atual) == null
                    || !versao(atual).equals(versao(anterior)))) {
                throw new RegraDeNegocioException("Qualidade nao aprovada para a versao atual do calculo.");
            }
            anterior = atual;
        }
    }

    public boolean concluidaValida(Long id, String rodada, Etapa nome) {
        try {
            exigirPredecessora(id, rodada, nome);
            var atual = exigirConcluida(id, rodada, nome);
            if (nome.anterior() != null) {
                var anterior = exigirConcluida(id, rodada, nome.anterior());
                if (anterior.getEncerradaEm() == null || atual.getIniciadaEm() == null
                        || atual.getIniciadaEm().isBefore(anterior.getEncerradaEm())) return false;
                if (nome == Etapa.QUALIDADE && (!qualidadeAprovada(atual)
                        || versao(atual) == null || !versao(atual).equals(versao(anterior)))) return false;
                if (nome == Etapa.PUBLICACAO && (versao(atual) == null
                        || !versao(atual).equals(versao(anterior)))) return false;
            }
            return true;
        } catch (RegraDeNegocioException recusa) { return false; }
    }

    public void exigirVersaoPublicavel(Long id, String rodada, Long versaoId) {
        exigirPredecessora(id, rodada, Etapa.PUBLICACAO);
        var qualidade = exigirConcluida(id, rodada, Etapa.QUALIDADE);
        if (!versaoId.equals(versao(qualidade))) {
            throw new RegraDeNegocioException("A versao solicitada nao corresponde a ultima qualidade aprovada.");
        }
    }
}
