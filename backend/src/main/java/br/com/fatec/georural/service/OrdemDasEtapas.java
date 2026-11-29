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

    public void exigirPredecessora(Long execucaoId, String rodada, Etapa etapa) {
        Etapa anterior = etapa.anterior();
        if (anterior == null) {
            return;
        }

        // A PUBLICACAO e a excecao deliberada: ela ja reconfere a
        // qualidade por dentro, no PKG_CALCULO.publicar, e recusa se
        // nao passar. Exigir a etapa QUALIDADE antes dela seria o mesmo
        // portao duas vezes -- e o gestor que publica nao e quem roda o
        // pipeline.
        if (etapa == Etapa.PUBLICACAO) {
            return;
        }

        Optional<EtapaExecucao> ultima =
                etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(execucaoId, anterior);

        if (ultima.isEmpty()) {
            throw new RegraDeNegocioException("A etapa " + etapa + " nao pode rodar antes da "
                    + anterior + ", que ainda nao rodou nesta rodada. Rode "
                    + anterior + " primeiro, ou use POST /api/v1/rodadas/" + rodada
                    + "/executar para encadear tudo na ordem.");
        }

        SituacaoEtapa situacao = ultima.get().getSituacao();
        if (!situacao.deixaSeguir()) {
            throw new RegraDeNegocioException("A etapa " + anterior + " desta rodada esta "
                    + situacao + ", entao " + etapa + " nao pode comecar. "
                    + "Reexecute a " + anterior + " ate ela concluir.");
        }
    }
}