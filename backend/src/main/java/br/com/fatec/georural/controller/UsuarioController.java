package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.UsuarioEdicaoRequest;
import br.com.fatec.georural.dto.request.UsuarioRequest;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.UsuarioResponse;
import br.com.fatec.georural.service.GestaoDeUsuarios;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// US#31. Nao existe rota de excluir usuario, e nao deve existir: a
// AUDITORIA guarda usu_id, e trilha que perde o responsavel quando
// alguem sai da equipe nao serve para auditar nada.
@RestController
@RequestMapping("/api/v1/usuarios")
public class UsuarioController {

    private final GestaoDeUsuarios usuarios;

    public UsuarioController(GestaoDeUsuarios usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping
    public Pagina<UsuarioResponse> listar(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) Long perfilId,
            @RequestParam(required = false) String status,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "20") int tamanho) {

        return usuarios.listar(busca, perfilId, status, pagina, tamanho);
    }

    @GetMapping("/perfis")
    public List<UsuarioResponse.PerfilResponse> perfis() {
        return usuarios.perfis();
    }

    @GetMapping("/divergencias")
    public List<UsuarioResponse.DivergenciaResponse> divergencias() {
        return usuarios.divergencias();
    }

    @GetMapping("/{id}")
    public UsuarioResponse detalhar(@PathVariable Long id) {
        return usuarios.detalhar(id);
    }

    @PostMapping
    @Auditavel(entidade = "USUARIO")
    public UsuarioResponse criar(@Valid @RequestBody UsuarioRequest pedido) {
        UsuarioResponse criado = usuarios.criar(pedido);
        ContextoDeAuditoria.registro(criado.id());
        ContextoDeAuditoria.depois(criado);
        return criado;
    }

    @PatchMapping("/{id}")
    @Auditavel(entidade = "USUARIO")
    public UsuarioResponse editar(@PathVariable Long id,
                                  @Valid @RequestBody UsuarioEdicaoRequest pedido) {
        ContextoDeAuditoria.registro(id);
        UsuarioResponse alterado = usuarios.editar(id, pedido);
        ContextoDeAuditoria.depois(alterado);
        return alterado;
    }

    @PostMapping("/{id}/desativar")
    @Auditavel(entidade = "USUARIO")
    public UsuarioResponse desativar(@PathVariable Long id) {
        ContextoDeAuditoria.registro(id);
        UsuarioResponse alterado = usuarios.definirAtivo(id, false);
        ContextoDeAuditoria.depois(alterado);
        return alterado;
    }

    @PostMapping("/{id}/reativar")
    @Auditavel(entidade = "USUARIO")
    public UsuarioResponse reativar(@PathVariable Long id) {
        ContextoDeAuditoria.registro(id);
        UsuarioResponse alterado = usuarios.definirAtivo(id, true);
        ContextoDeAuditoria.depois(alterado);
        return alterado;
    }

    @PostMapping("/{id}/reenviar-convite")
    @Auditavel(entidade = "USUARIO")
    public UsuarioResponse reenviarConvite(@PathVariable Long id) {
        ContextoDeAuditoria.registro(id);
        return usuarios.reenviarConvite(id);
    }
}