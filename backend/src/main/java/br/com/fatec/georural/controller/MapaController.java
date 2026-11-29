package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.MapaResponse;
import br.com.fatec.georural.service.Indicadores;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#05: os imoveis e seus resultados em um mapa.
//
// A resposta e um FeatureCollection de GeoJSON com duas garantias que o
// front depende: imovel sem resultado NAO ganha a chave do indicador
// (nada de "iae": null), e "indicadores" lista so o que aparece em pelo
// menos um imovel desta resposta -- e dali que sai a legenda.
@RestController
@RequestMapping("/api/v1/mapa")
public class MapaController {

    private final Indicadores indicadores;

    public MapaController(Indicadores indicadores) {
        this.indicadores = indicadores;
    }

    // A tolerancia e em metros e vale a pena explicar: a 500 m o limite
    // do Parana cai de 28.390 vertices para 953. Para um imovel de 24
    // ha, 500 m engoliria a feicao inteira -- por isso o padrao e 10 m,
    // e quem estiver com o mapa afastado pede mais.
    @GetMapping("/{versaoId}")
    public MapaResponse mapa(@PathVariable Long versaoId,
                             @RequestParam(defaultValue = "10") double tolerancia) {
        return indicadores.mapa(versaoId, Math.max(tolerancia, 0.01));
    }
}