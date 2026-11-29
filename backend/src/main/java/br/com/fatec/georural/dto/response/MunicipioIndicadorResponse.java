package br.com.fatec.georural.dto.response;

import java.util.List;

// US#21: os indicadores consolidados nos 399 municipios do Parana.
//
// UMA convencao de ordem, e ela vale para os dois campos de posicao:
// 1 E SEMPRE O PIOR. No ranking e no numero da faixa. Assim o front
// pinta "1" de vermelho e acerta em IRL e em IAE sem saber qual e qual.
//
// Isso so e possivel porque o SENTIDO do indicador esta no banco:
// "pior primeiro" nao e ordenar crescente. Em ICV valor alto e bom; em
// IDesmat valor alto e o problema.
public record MunicipioIndicadorResponse(
        String indicador,
        String nome,
        String sentido,
        String unidade,
        Long versaoId,
        String competencia,
        String situacaoDaVersao,
        String ordenacao,
        String escala,
        List<Faixa> faixas,
        Resumo resumo,
        List<Linha> municipios) {

    // ordem vai sempre do valor mais baixo para o mais alto, que e a
    // ordem da legenda. faixaNaQualidade aplica o sentido: num
    // indicador MENOR_MELHOR ela sai invertida em relacao a ordem, e e
    // assim mesmo.
    public record Faixa(int ordem, int faixaNaQualidade, Double de, Double ate,
                        String rotulo, long municipios) {
    }

    public record Resumo(int total, int comDados, int semDados,
                         Double minimo, Double maximo, Double media, Double somaHectares) {
    }

    // ranking e faixa sao NULOS no municipio sem dado. Ele nao e o pior,
    // e desconhecido -- juntar os dois mentiria no mapa.
    public record Linha(Integer ranking, String codigoIbge, String nome, String uf,
                        int imoveis, Double mediaPct, Double somaHa, Double areaBaseHa,
                        Integer faixa, Integer faixaNaQualidade) {
    }
}