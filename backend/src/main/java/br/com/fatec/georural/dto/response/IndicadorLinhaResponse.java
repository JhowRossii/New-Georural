package br.com.fatec.georural.dto.response;

// US#18, uma linha da tabela: um imovel num indicador numa versao.
public record IndicadorLinhaResponse(
        Long versaoId,
        String indicador,
        String competencia,
        String situacaoDaVersao,
        String imovel,
        String municipio,
        Double areaBaseHa,
        Double valorHa,
        Double valorPct,
        int ocorrencias) {
}