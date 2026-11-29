package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.MovimentacaoZona;

import java.time.Instant;

// Uma chegada do arquivo a uma zona. A zona de origem nao vem aqui de
// proposito: ela e a zona da linha anterior da mesma trajetoria.
public record MovimentacaoResponse(
        String zona,
        String detalhe,
        String responsavel,
        Instant ocorridoEm) {

    public static MovimentacaoResponse de(MovimentacaoZona movimentacao) {
        return new MovimentacaoResponse(
                movimentacao.getZona().name(),
                movimentacao.getDetalhe(),
                movimentacao.getResponsavel().getNome(),
                movimentacao.getOcorridoEm());
    }
}
