package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.Map;

// Uma tentativa de etapa, como a API mostra.
//
// resultado vem como objeto, nao como texto: o CLOB guarda JSON e
// devolver a string crua obrigaria o front a fazer JSON.parse e a
// descobrir sozinho quando o campo e nulo.
public record EtapaResponse(
        String nome,
        int tentativa,
        String situacao,
        String mensagem,
        Instant iniciadaEm,
        Instant encerradaEm,
        Map<String, Object> resultado) {
}
