package br.com.fatec.georural.dto.esquema;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// O que o tip_esquema guarda: o que cada tipo de conjunto espera
// encontrar no arquivo. Lido pelo LeitorDeEsquema, usado pela validacao
// da US#08.
public record EsquemaDoTipo(
        int versao,
        List<Integer> srsAceitos,
        LimitesGeograficos limites,
        List<CamadaEsperada> camadas,

        // Dominio das classes de pixel, para fonte em raster. O PRODES
        // tem 42, lidas do .qml que acompanha o GeoTIFF. Nao sao usadas
        // na US#08: a contagem por pixel e da etapa de CALCULO, porque o
        // raster do PRODES cobre 8,5 milhoes de km2 e nao se varre numa
        // requisicao. Ficam aqui para o marco 4 nao ter que redescobrir.
        Map<String, String> classesDePixel) {

    public Optional<CamadaEsperada> camada(String nome) {
        if (camadas == null) {
            return Optional.empty();
        }
        return camadas.stream().filter(c -> c.reconhece(nome)).findFirst();
    }

    public boolean aceitaSrs(Integer srs) {
        return srs != null && srsAceitos != null && srsAceitos.contains(srs);
    }
}
