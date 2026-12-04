package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.List;

// O estado inteiro de uma rodada. E a resposta que permite a etapa
// seguinte -- em outro processo, depois de um reinicio -- saber onde a
// anterior parou, sabendo so o identificador.
public record RodadaResponse(
        String rodada,
        boolean aberta,
        Long conjuntoId,
        String conjuntoNome,
        Long arquivoId,
        String arquivoNome,
        String competencia,
        String abertaPor,
        Instant abertaEm,
        Instant encerradaEm,
        List<EtapaResponse> etapas,
        boolean requerIndicador) {
}
