package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.List;

// US#15. O hash e a prova de que o numero divulgado e sempre o mesmo:
// ele cobre cabecalho, insumos, parametros da regra e resultados.
public record VersaoResponse(
        Long id,
        String indicador,
        Long regraId,
        Integer regraVersao,
        String competencia,
        String situacao,
        int registros,
        String hash,
        Instant calculadaEm,
        Instant publicadaEm,
        List<InsumoResponse> insumos) {

    public record InsumoResponse(String papel, String rodada, String camada, int feicoes) {
    }
}