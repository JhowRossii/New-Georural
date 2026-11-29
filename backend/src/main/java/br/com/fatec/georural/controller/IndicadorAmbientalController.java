package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.CalculoAmbientalRequest;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.IndicadoresAmbientais;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// US#22 (ICV), US#12 (IRL), US#24 (ISAP), US#25 (IDesmat), US#26 (IFC)
// e US#23 (IAPP).
//
// Uma rota so para os seis, com a sigla no caminho. O IAE fica na rota
// propria dele: foi provado ali e nao se mexe em calculo provado para
// deixar simetrico.
//
// O caminho termina em /calcular de proposito, para nao disputar
// resolucao com /rodadas/{rodada}/indicadores/iae.
@RestController
@RequestMapping("/api/v1")
public class IndicadorAmbientalController {

    private final IndicadoresAmbientais ambientais;

    public IndicadorAmbientalController(IndicadoresAmbientais ambientais) {
        this.ambientais = ambientais;
    }

    @PostMapping("/rodadas/{rodada}/indicadores/{sigla}/calcular")
    @Auditavel(entidade = "VERSAO_RESULTADO")
    public VersaoResponse calcular(@PathVariable String rodada,
                                   @PathVariable String sigla,
                                   @Valid @RequestBody CalculoAmbientalRequest pedido,
                                   @AuthenticationPrincipal UsuarioAutenticado autenticado) {

        var versao = ambientais.calcular(sigla, rodada, pedido, autenticado.id());
        ContextoDeAuditoria.depois(versao);
        return versao;
    }
}