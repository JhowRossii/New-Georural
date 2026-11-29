package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.RegraRequest;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.RegraResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.Regras;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// US#14: regras e parametros de calculo, com historico.
@RestController
@RequestMapping("/api/v1/regras")
public class RegraController {

    private final Regras regras;

    public RegraController(Regras regras) {
        this.regras = regras;
    }

    @GetMapping
    public Pagina<RegraResponse> listar() {
        return Pagina.unica(regras.listar().stream().map(RegraResponse::de).toList());
    }

    // O historico do indicador: todas as versoes, da mais nova para a
    // mais velha. E isto que a US#14 chama de "historico de cada
    // mudanca" -- nao ha log de edicao porque nao ha edicao.
    @GetMapping("/{indicador}")
    public Pagina<RegraResponse> historico(@PathVariable String indicador) {
        return Pagina.unica(regras.doIndicador(indicador).stream().map(RegraResponse::de).toList());
    }

    @GetMapping("/{indicador}/vigente")
    public RegraResponse vigente(@PathVariable String indicador) {
        return RegraResponse.de(regras.vigente(indicador));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Auditavel(entidade = "REGRA_CALCULO")
    public RegraResponse criar(@Valid @RequestBody RegraRequest pedido,
                               @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        var regra = RegraResponse.de(regras.criar(pedido, autenticado.id()));
        ContextoDeAuditoria.depois(regra);
        return regra;
    }

    @PostMapping("/{id}/promover")
    @Auditavel(entidade = "REGRA_CALCULO")
    public RegraResponse promover(@PathVariable Long id) {
        var regra = RegraResponse.de(regras.promover(id));
        ContextoDeAuditoria.depois(regra);
        return regra;
    }
}