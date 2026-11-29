package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.TipoConjunto;

import java.util.List;

public record TipoConjuntoResponse(
        Long id,
        String codigo,
        String nome,
        List<String> formatos,
        List<String> indicadores) {

    public static TipoConjuntoResponse de(TipoConjunto tipo) {
        return new TipoConjuntoResponse(
                tipo.getId(),
                tipo.getCodigo(),
                tipo.getNome(),
                tipo.listaDeFormatos(),
                tipo.listaDeIndicadores());
    }
}
