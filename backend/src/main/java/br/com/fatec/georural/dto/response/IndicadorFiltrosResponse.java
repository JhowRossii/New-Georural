package br.com.fatec.georural.dto.response;

import java.util.List;

// US#18, as listas de apoio dos seletores: o front nao chuta valor.
public record IndicadorFiltrosResponse(
        List<String> indicadores,
        List<String> competencias,
        List<String> municipios,
        List<VersaoResumida> versoes) {

    public record VersaoResumida(Long id, String indicador, String competencia,
                                 String situacao, int registros) {
    }
}