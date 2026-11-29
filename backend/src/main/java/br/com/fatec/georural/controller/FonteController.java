package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.dto.request.FonteRequest;
import br.com.fatec.georural.dto.request.SituacaoFonteRequest;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.FonteResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.FonteService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;


// Quem produz o dado. Primeira metade da US#06.
@RestController
@RequestMapping("/api/v1/fontes")
public class FonteController {

    private static final String ENTIDADE = "FONTE_DO_DADO";

    private final FonteService servico;

    public FonteController(FonteService servico) {
        this.servico = servico;
    }

    @GetMapping
    public Pagina<FonteResponse> listar() {
        return Pagina.unica(servico.listar());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Auditavel(entidade = ENTIDADE)
    public FonteResponse cadastrar(@RequestBody @Valid FonteRequest pedido,
                                   @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        return servico.cadastrar(pedido, autenticado.id());
    }

    @PutMapping("/{id}")
    @Auditavel(entidade = ENTIDADE)
    public FonteResponse editar(@PathVariable Long id,
                                @RequestBody @Valid FonteRequest pedido) {
        return servico.editar(id, pedido);
    }

    @PatchMapping("/{id}/situacao")
    @Auditavel(entidade = ENTIDADE)
    public FonteResponse alterarSituacao(@PathVariable Long id,
                                         @RequestBody @Valid SituacaoFonteRequest pedido) {
        return servico.alterarSituacao(id, pedido.ativa());
    }
}
