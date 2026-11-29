package br.com.fatec.georural.dto.response;

import java.util.List;

// US#18, os graficos. O back entrega agregado; o front nao soma nada --
// dois lugares somando a mesma coisa divergem no dia em que um muda.
public record IndicadorSerieResponse(
        String indicador,
        String escala,
        List<Faixa> faixas,
        Resumo resumo) {

    // Intervalo [de, ate), menos a ultima faixa, que inclui o ate.
    public record Faixa(int ordem, Double de, Double ate, String rotulo, long imoveis) {
    }

    public record Resumo(long imoveis, Double minimo, Double maximo, Double media,
                         Double somaHectares) {
    }
}