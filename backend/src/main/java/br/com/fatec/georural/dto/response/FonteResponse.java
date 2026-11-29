package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.FonteDoDado;

import java.time.Instant;

public record FonteResponse(
        Long id,
        String nome,
        String sigla,
        String esfera,
        String url,
        boolean ativa,
        String cadastradaPor,
        Instant cadastradaEm) {

    public static FonteResponse de(FonteDoDado fonte) {
        return new FonteResponse(
                fonte.getId(),
                fonte.getNome(),
                fonte.getSigla(),
                fonte.getEsfera().name(),
                fonte.getUrl(),
                fonte.ativa(),
                fonte.getCadastradaPor().getNome(),
                fonte.getDataCadastro());
    }
}
