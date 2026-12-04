package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.EtapaExecucaoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

// US#10: encadear as etapas automaticas numa chamada so.
//
// A cadeia PARA na primeira que nao deixa seguir, e devolve o estado da
// rodada do jeito que ficou. Nao existe "continuar apesar de" -- etapa
// que falhou tem reexecucao propria, que e a outra metade da US.
//
// A PUBLICACAO fica de fora: no enum ela e a unica com automatica()
// falso, porque a US#15 a define como decisao do gestor.
@Service
public class Pipeline {

    private static final Logger log = LoggerFactory.getLogger(Pipeline.class);

    private final Rodadas rodadas;
    private final EtapaValidacao validacao;
    private final EtapaTratamento tratamento;
    private final EtapaQualidade qualidade;
    private final EtapaExecucaoRepository etapas;
    private final OrdemDasEtapas ordem;

    public Pipeline(Rodadas rodadas, EtapaValidacao validacao, EtapaTratamento tratamento,
                    EtapaQualidade qualidade, EtapaExecucaoRepository etapas, OrdemDasEtapas ordem) {
        this.rodadas = rodadas;
        this.validacao = validacao;
        this.tratamento = tratamento;
        this.qualidade = qualidade;
        this.etapas = etapas;
        this.ordem = ordem;
    }

    public record Passo(String etapa, String situacao, String mensagem) {
    }

    public record Resultado(String rodada, boolean completou, String parouEm,
                            List<Passo> passos, RodadaResponse estado) {
    }

    public Resultado executar(String rodada, Long usuarioId) {
        var execucao = rodadas.exigir(rodada);
        List<Passo> passos = new ArrayList<>();

        for (Etapa etapa : Etapa.values()) {
            if (etapa == Etapa.PUBLICACAO) {
                if (ordem.concluidaValida(execucao.getId(), rodada, etapa)) {
                    passos.add(new Passo(etapa.name(), "JA_CONCLUIDA", "Versao publicada."));
                    continue;
                }
                passos.add(new Passo(etapa.name(), "MANUAL", "Aguardando publicacao pelo gestor."));
                return new Resultado(rodada, false, etapa.name(), passos, rodadas.estado(rodada));
            }
            if (ordem.concluidaValida(execucao.getId(), rodada, etapa)) {
                passos.add(new Passo(etapa.name(), "JA_CONCLUIDA",
                        "Pulada: ja havia tentativa concluida nesta rodada."));
                continue;
            }

            // O CALCULO nao entra na cadeia automatica porque ele exige
            // escolha: qual indicador, de qual camada, de qual rodada.
            // Encadear "o calculo" sem dizer qual seria inventar
            // parametro, e parametro inventado vira numero errado.
            if (etapa == Etapa.CALCULO) {
                passos.add(new Passo(etapa.name(), "MANUAL",
                        "Aguardando definicao do indicador e das bases tratadas necessarias ao calculo."));
                return new Resultado(rodada, false, etapa.name(), passos, rodadas.estado(rodada));
            }

            try {
                rodar(etapa, rodada, usuarioId);
            } catch (RegraDeNegocioException recusa) {
                log.info("Cadeia da rodada {} parou em {}: {}", rodada, etapa, recusa.getMessage());
                passos.add(new Passo(etapa.name(), "RECUSADA", recusa.getMessage()));
                return new Resultado(rodada, false, etapa.name(), passos, rodadas.estado(rodada));
            }

            var ultima = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(
                    execucao.getId(), etapa);
            SituacaoEtapa situacao = ultima.map(e -> e.getSituacao()).orElse(SituacaoEtapa.FALHOU);
            passos.add(new Passo(etapa.name(), situacao.name(),
                    ultima.map(e -> e.getMensagem()).orElse(null)));

            if (!situacao.deixaSeguir() || !ordem.concluidaValida(execucao.getId(), rodada, etapa)) {
                return new Resultado(rodada, false, etapa.name(), passos, rodadas.estado(rodada));
            }
        }
        return new Resultado(rodada, true, null, passos, rodadas.estado(rodada));
    }

    private void rodar(Etapa etapa, String rodada, Long usuarioId) {
        switch (etapa) {
            case VALIDACAO -> validacao.executar(rodada, usuarioId);
            case TRATAMENTO -> tratamento.executar(rodada, usuarioId);
            case QUALIDADE -> qualidade.executar(rodada, usuarioId);
            default -> throw new RegraDeNegocioException(
                    "A etapa " + etapa + " nao entra na cadeia automatica.");
        }
    }

}
