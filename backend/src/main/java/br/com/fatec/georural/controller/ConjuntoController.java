package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.entity.Operacao;
import br.com.fatec.georural.dto.request.ConjuntoRequest;
import br.com.fatec.georural.dto.request.SituacaoConjuntoRequest;
import br.com.fatec.georural.dto.request.TesteApiRequest;
import br.com.fatec.georural.dto.response.ConjuntoResponse;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.TesteApiResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.ConjuntoService;
import br.com.fatec.georural.service.TestadorDeApi;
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


// Cada camada que entra na plataforma. Segunda metade da US#06.
@RestController
@RequestMapping("/api/v1/conjuntos")
public class ConjuntoController {

    private static final String ENTIDADE = "CONJUNTO_DADOS";

    private final ConjuntoService servico;
    private final TestadorDeApi testador;

    public ConjuntoController(ConjuntoService servico, TestadorDeApi testador) {
        this.servico = servico;
        this.testador = testador;
    }

    @GetMapping
    public Pagina<ConjuntoResponse> listar() {
        return Pagina.unica(servico.listar());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Auditavel(entidade = ENTIDADE)
    public ConjuntoResponse cadastrar(@RequestBody @Valid ConjuntoRequest pedido,
                                      @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        return servico.cadastrar(pedido, autenticado.id());
    }

    @PutMapping("/{id}")
    @Auditavel(entidade = ENTIDADE)
    public ConjuntoResponse editar(@PathVariable Long id,
                                   @RequestBody @Valid ConjuntoRequest pedido) {
        return servico.editar(id, pedido);
    }

    @PatchMapping("/{id}/situacao")
    @Auditavel(entidade = ENTIDADE)
    public ConjuntoResponse alterarSituacao(@PathVariable Long id,
                                            @RequestBody @Valid SituacaoConjuntoRequest pedido) {
        return servico.alterarSituacao(id, pedido.situacao());
    }

    // POST que nao grava nada, por isso a operacao e declarada em vez
    // de deduzida do verbo. Fica auditado de proposito: aqui o
    // servidor sai para a internet com um endereco que alguem digitou,
    // e quem pediu isso precisa ficar registrado.
    @PostMapping("/testar-api")
    @Auditavel(entidade = ENTIDADE, operacao = Operacao.API_ACCESS)
    public TesteApiResponse testarApi(@RequestBody @Valid TesteApiRequest pedido) {
        return testador.testar(pedido.endpoint(), pedido.formato());
    }
}
