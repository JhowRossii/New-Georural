package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.MunicipioCargaResponse;
import br.com.fatec.georural.dto.response.MunicipioIndicadorResponse;
import br.com.fatec.georural.service.Municipios;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#21. A rota do consolidado e /indicadores/{sigla}/municipios e nao
// /indicadores/municipios: a segunda cairia no mesmo lugar que "buscar
// o indicador de sigla municipios".
@RestController
@RequestMapping("/api/v1")
public class MunicipioController {

    private final Municipios municipios;

    public MunicipioController(Municipios municipios) {
        this.municipios = municipios;
    }

    @PostMapping("/municipios/carregar")
    @Auditavel(entidade = "MUNICIPIO")
    public MunicipioCargaResponse carregar(
            @RequestParam String rodada,
            @RequestParam(defaultValue = "PR_Municipios_2025") String camada) {

        var resposta = new MunicipioCargaResponse(rodada, camada,
                municipios.carregarMalha(rodada, camada), null);
        ContextoDeAuditoria.depois(resposta);
        return resposta;
    }

    @PostMapping("/rodadas/{rodada}/municipios/atribuir")
    @Auditavel(entidade = "FEICAO_MUNICIPIO")
    public MunicipioCargaResponse atribuir(
            @PathVariable String rodada,
            @RequestParam(defaultValue = "Area_do_Imovel") String camada) {

        var resposta = new MunicipioCargaResponse(rodada, camada, null,
                municipios.atribuir(rodada, camada));
        ContextoDeAuditoria.depois(resposta);
        return resposta;
    }

    @GetMapping("/indicadores/{sigla}/municipios")
    public MunicipioIndicadorResponse consolidado(
            @PathVariable String sigla,
            @RequestParam(required = false) Long versao,
            @RequestParam(defaultValue = "PIOR_PRIMEIRO") String ordenacao,
            @RequestParam(defaultValue = "5") int faixas,
            @RequestParam(defaultValue = "true") boolean incluirSemDados) {

        return municipios.consolidado(sigla, versao, ordenacao, faixas, incluirSemDados);
    }
}