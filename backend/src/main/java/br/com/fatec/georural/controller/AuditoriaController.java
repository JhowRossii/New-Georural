package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.AuditoriaResponse;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.service.ConsultaDeAuditoria;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/auditoria")
public class AuditoriaController {
    private final ConsultaDeAuditoria consulta;
    public AuditoriaController(ConsultaDeAuditoria consulta) {
        this.consulta = consulta;
    }
    @GetMapping
    public Pagina<AuditoriaResponse> listar(
            @RequestParam(required = false) String acao,
            @RequestParam(required = false) Long usuarioId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho) {
        return consulta.listar(acao, usuarioId, de, ate, pagina, tamanho);
    }
}
