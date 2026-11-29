package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.ComparacaoResponse;
import br.com.fatec.georural.service.ComparacaoDeVersoes;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#19. Rota de leitura, entao sem @Auditavel: o
// VerificadorDeRotasAuditadas so exige a anotacao em POST, PUT, PATCH e
// DELETE. /versoes/comparar nao disputa com /versoes/{id} porque o
// PathPattern do Spring prefere o segmento literal ao variavel.
@RestController
@RequestMapping("/api/v1")
public class ComparacaoController {

    private final ComparacaoDeVersoes comparacao;

    public ComparacaoController(ComparacaoDeVersoes comparacao) {
        this.comparacao = comparacao;
    }

    @GetMapping("/versoes/comparar")
    public ComparacaoResponse comparar(@RequestParam Long a, @RequestParam Long b) {
        return comparacao.comparar(a, b);
    }
}