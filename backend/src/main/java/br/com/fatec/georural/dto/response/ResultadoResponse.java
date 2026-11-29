package br.com.fatec.georural.dto.response;

import java.util.List;

// US#04: "em hectares e em percentual, E quais embargos atingem o
// imovel". Os detalhes sao a segunda metade do pedido.
//
// A soma de detalhes[].areaHa pode passar de valorHa, e isso NAO e
// erro: no total a sobreposicao entre embargos conta uma vez so, na
// lista conta em cada embargo.
public record ResultadoResponse(
        Long id,
        String identificador,
        Double areaBaseHa,
        Double valorHa,
        Double valorPct,
        int ocorrencias,
        List<DetalheResponse> detalhes) {

    public record DetalheResponse(String categoria, String identificador,
                                  Double areaHa, Double pct) {
    }
}