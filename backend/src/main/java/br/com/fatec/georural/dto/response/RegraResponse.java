package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.RegraCalculo;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public record RegraResponse(
        Long id,
        String indicador,
        Integer versao,
        String descricao,
        String situacao,
        LocalDate vigenteDe,
        Instant criadaEm,
        List<ParametroResponse> parametros) {

    public record ParametroResponse(String chave, String valor, String unidade, String descricao) {
    }

    public static RegraResponse de(RegraCalculo regra) {
        return new RegraResponse(
                regra.getId(), regra.getIndicador(), regra.getVersao(), regra.getDescricao(),
                regra.getSituacao().name(), regra.getVigenteDe(), regra.getCriadaEm(),
                regra.getParametros().stream()
                        .sorted(Comparator.comparing(p -> p.getChave()))
                        .map(p -> new ParametroResponse(p.getChave(), p.getValor(),
                                p.getUnidade(), p.getDescricao()))
                        .toList());
    }
}