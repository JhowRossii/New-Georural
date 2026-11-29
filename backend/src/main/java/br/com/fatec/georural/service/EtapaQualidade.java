package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.EtapaExecucaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

// US#10: a QUALIDADE como etapa do pipeline, nao como funcao escondida
// dentro do publicar.
//
// Ela nao calcula nada novo: chama a PKG_CALCULO.qualidade da versao
// que o CALCULO gerou e registra o veredito como tentativa. O valor de
// ser etapa e esse -- fica no historico que a qualidade rodou, quando,
// em qual versao e o que ela disse.
//
// Veredito ruim e COM_RESSALVA, nao FALHOU: a etapa fez o trabalho
// dela. Quem decide o que fazer com um numero reprovado e o gestor, na
// US#15, e uma versao reprovada ja nao publica.
@Service
public class EtapaQualidade {

    private final Rodadas rodadas;
    private final Indicadores indicadores;
    private final EtapaExecucaoRepository etapas;
    private final ObjectMapper json;

    public EtapaQualidade(Rodadas rodadas, Indicadores indicadores,
                          EtapaExecucaoRepository etapas, ObjectMapper json) {
        this.rodadas = rodadas;
        this.indicadores = indicadores;
        this.etapas = etapas;
        this.json = json;
    }

    @Transactional
    public RodadaResponse executar(String rodada, Long usuarioId) {
        var execucao = rodadas.exigir(rodada);
        Long versaoId = versaoDoCalculo(execucao.getId(), rodada);

        var etapa = rodadas.iniciar(rodada, Etapa.QUALIDADE);
        try {
            var veredito = indicadores.qualidade(versaoId);

            Map<String, Object> resultado = new LinkedHashMap<>();
            resultado.put("versaoId", versaoId);
            resultado.put("aprovada", veredito.aprovada());
            resultado.put("veredito", veredito.veredito());

            rodadas.concluir(etapa.getId(),
                    veredito.aprovada() ? SituacaoEtapa.CONCLUIDA : SituacaoEtapa.COM_RESSALVA,
                    veredito.aprovada()
                            ? "Versao " + versaoId + " aprovada na conferencia de qualidade."
                            : "Versao " + versaoId + " com ressalva: " + veredito.veredito(),
                    resultado);

        } catch (RuntimeException falha) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    recorte(falha.getMessage()), null);
            throw falha;
        }
        return rodadas.estado(rodada);
    }

    // A versao sai do resultado da ultima tentativa de CALCULO, gravado
    // no banco. E o contrato da D5: a etapa seguinte descobre o que
    // precisa consultando a rodada, nunca um campo em memoria.
    private Long versaoDoCalculo(Long execucaoId, String rodada) {
        var calculo = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(
                execucaoId, Etapa.CALCULO);

        if (calculo.isEmpty() || calculo.get().getResultado() == null) {
            throw new RegraDeNegocioException("A rodada " + rodada
                    + " nao tem resultado de CALCULO com versao gravada. "
                    + "A qualidade confere a versao que o calculo gerou.");
        }

        Object versao = comoMapa(calculo.get().getResultado()).get("versaoId");
        if (versao == null) {
            throw new RegraDeNegocioException("O resultado do CALCULO da rodada " + rodada
                    + " nao traz versaoId.");
        }
        return Long.valueOf(versao.toString());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> comoMapa(String texto) {
        return json.readValue(texto, LinkedHashMap.class);
    }

    private static String recorte(String mensagem) {
        if (mensagem == null) {
            return "A etapa de qualidade falhou.";
        }
        return mensagem.length() > 390 ? mensagem.substring(0, 390) : mensagem;
    }
}