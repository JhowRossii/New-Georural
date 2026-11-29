package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.LinhagemResponse;
import br.com.fatec.georural.service.Linhagem;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// US#17, a linhagem. Leitura, entao sem @Auditavel.
@RestController
@RequestMapping("/api/v1")
public class LinhagemController {

    private final Linhagem linhagem;

    public LinhagemController(Linhagem linhagem) {
        this.linhagem = linhagem;
    }

    @GetMapping("/versoes/{id}/linhagem")
    public LinhagemResponse linhagem(@PathVariable Long id) {
        return linhagem.de(id);
    }
}