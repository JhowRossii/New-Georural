package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

// As etapas CALCULO e PUBLICACAO, no contrato da M2.2.
//
// Sao etapas de verdade, nao atalhos: abrem e fecham tentativa na
// ETAPA_EXECUCAO como a VALIDACAO e o TRATAMENTO. E o que permite ao
// Airflow, no marco 6, reexecutar so a que falhou.
@Service
public class EtapaIndicador {

    private static final Logger log = LoggerFactory.getLogger(EtapaIndicador.class);

    private final Rodadas rodadas;
    private final Indicadores indicadores;

    public EtapaIndicador(Rodadas rodadas, Indicadores indicadores) {
        this.rodadas = rodadas;
        this.indicadores = indicadores;
    }

    // US#04. As camadas vem explicitas de proposito: o pacote do CAR
    // traz tres (imovel, cobertura e reserva) e adivinhar qual e a do
    // imovel seria chute. Quem chama descobre os nomes no
    // GET /rodadas/{rodada}/tratamento.
    public VersaoResponse calcularIae(String rodada, String camadaImovel,
                                      String rodadaEmbargo, String camadaEmbargo,
                                      String competencia, Long usuarioId) {

        var dados = rodadas.dadosDaEtapa(rodada);
        var execucaoEmbargo = rodadas.exigir(rodadaEmbargo);
        var etapa = rodadas.iniciar(rodada, Etapa.CALCULO);

        try {
            Long versaoId = indicadores.calcularIae(dados.execucaoId(), camadaImovel,
                    execucaoEmbargo.getId(), camadaEmbargo, competencia, usuarioId);

            var versao = indicadores.versao(versaoId).orElseThrow(() ->
                    new RegraDeNegocioException("A versao foi calculada mas nao voltou do banco."));

            var retrato = new LinkedHashMap<String, Object>();
            retrato.put("versaoId", versao.id());
            retrato.put("indicador", versao.indicador());
            retrato.put("registros", versao.registros());
            retrato.put("hash", versao.hash());
            retrato.put("camadaImovel", camadaImovel);
            retrato.put("camadaEmbargo", camadaEmbargo);
            retrato.put("rodadaEmbargo", rodadaEmbargo);

            rodadas.concluir(etapa.getId(), SituacaoEtapa.CONCLUIDA,
                    "IAE calculado para " + versao.registros() + " imovel(is). Versao "
                    + versao.id() + ", ainda nao publicada.", retrato);
            return versao;

        } catch (RuntimeException falha) {
            log.error("Falha ao calcular o IAE da rodada {}: {}", rodada, falha.toString(), falha);
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    mensagemDe(falha), Map.of("calculado", false));
            throw falha;
        }
    }

    // US#15. A publicacao fecha a etapa PUBLICACAO na rodada que
    // produziu a versao -- e por isso a cadeia do pipeline fica
    // completa sem a publicacao precisar de rodada propria.
    public VersaoResponse publicar(Long versaoId, Long usuarioId) {
        var versao = indicadores.versao(versaoId).orElseThrow(() ->
                new RegraDeNegocioException("A versao " + versaoId + " nao existe."));

        String rodada = versao.insumos().stream()
                .filter(i -> "IMOVEL".equals(i.papel()))
                .map(VersaoResponse.InsumoResponse::rodada)
                .findFirst()
                .orElseThrow(() -> new RegraDeNegocioException(
                        "A versao " + versaoId + " nao registra de qual rodada vieram os imoveis."));

        var etapa = rodadas.iniciarPublicacao(rodada, versaoId);
        try {
            indicadores.publicar(versaoId, usuarioId);
            var publicada = indicadores.versao(versaoId).orElseThrow();
            rodadas.concluir(etapa.getId(), SituacaoEtapa.CONCLUIDA,
                    "Versao " + versaoId + " publicada e congelada. Hash " + publicada.hash() + ".",
                    Map.of("versaoId", versaoId, "hash", publicada.hash()));
            return publicada;

        } catch (RuntimeException falha) {
            log.error("Falha ao publicar a versao {}: {}", versaoId, falha.toString());
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    mensagemDe(falha), Map.of("versaoId", versaoId, "publicada", false));
            throw falha;
        }
    }

    // O ORA-20051 e companhia ja vem com frase pronta do PL/SQL; o que
    // o driver acrescenta em volta so atrapalha quem le.
    private static String mensagemDe(RuntimeException falha) {
        String texto = falha.getMessage() == null ? falha.toString() : falha.getMessage();
        int corte = texto.indexOf("ORA-2");
        if (corte >= 0) {
            int fim = texto.indexOf("\n", corte);
            return fim > corte ? texto.substring(corte, fim).trim() : texto.substring(corte).trim();
        }
        return texto.length() > 500 ? texto.substring(0, 500) : texto;
    }
}