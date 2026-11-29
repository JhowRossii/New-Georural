package br.com.fatec.georural.dto.esquema;

import java.util.List;

// Um campo que o arquivo precisa trazer, como o tip_esquema declara.
//
// dominio vem SEM ACENTO e em maiusculas: o validador normaliza os dois
// lados antes de comparar, porque as fontes divergem na grafia do mesmo
// valor -- "GUARATUBA" no INPE contra "Coronel Domingos Soares" no CAR,
// "PARANA" contra "Parana" contra "PR".
public record CampoEsperado(
        String nome,
        TipoDeCampo tipo,
        boolean obrigatorio,
        Integer tamanhoMaximo,
        Double minimo,
        Double maximo,
        String formato,
        String unidade,
        List<String> dominio,
        String observacao) {

    public boolean temDominio() {
        return dominio != null && !dominio.isEmpty();
    }

    public boolean temFaixa() {
        return minimo != null || maximo != null;
    }
}
