package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.IndicadorFiltrosResponse;
import br.com.fatec.georural.dto.response.IndicadorLinhaResponse;
import br.com.fatec.georural.dto.response.IndicadorSerieResponse;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.service.ConsultaDeIndicadores;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#18. Tres rotas de leitura: a tabela, as series dos graficos e as
// listas de apoio dos seletores.
@RestController
@RequestMapping("/api/v1/indicadores")
public class ConsultaIndicadorController {

    private final ConsultaDeIndicadores consulta;

    public ConsultaIndicadorController(ConsultaDeIndicadores consulta) {
        this.consulta = consulta;
    }

    @GetMapping("/resultados")
    public Pagina<IndicadorLinhaResponse> resultados(
            @RequestParam(required = false) String indicador,
            @RequestParam(required = false) Long versao,
            @RequestParam(required = false) String imovel,
            @RequestParam(required = false) String municipio,
            @RequestParam(required = false) String competencia,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "50") int tamanho) {

        return consulta.resultados(indicador, versao, imovel, municipio, competencia,
                pagina, tamanho);
    }

    @GetMapping("/series")
    public IndicadorSerieResponse series(
            @RequestParam(required = false) String indicador,
            @RequestParam(required = false) Long versao,
            @RequestParam(required = false) String imovel,
            @RequestParam(required = false) String municipio,
            @RequestParam(required = false) String competencia,
            @RequestParam(defaultValue = "10") int faixas) {

        return consulta.series(indicador, versao, imovel, municipio, competencia, faixas);
    }

    @GetMapping("/filtros")
    public IndicadorFiltrosResponse filtros() {
        return consulta.filtros();
    }
}