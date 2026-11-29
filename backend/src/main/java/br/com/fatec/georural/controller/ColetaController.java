package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.ColetaResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.ColetaPorApi;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#29. Uma rota so, e e esta que o Airflow chama na varredura das 5h.
@RestController
@RequestMapping("/api/v1/conjuntos/{conjuntoId}")
public class ColetaController {

    private final ColetaPorApi coleta;

    public ColetaController(ColetaPorApi coleta) {
        this.coleta = coleta;
    }

    @PostMapping("/coletar")
    @Auditavel(entidade = "ARQUIVO_BRUTO")
    public ColetaResponse coletar(@PathVariable Long conjuntoId,
                                  @RequestParam(required = false) String competencia,
                                  @RequestParam(defaultValue = "false") boolean processar,
                                  @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        ColetaResponse resposta = coleta.coletar(conjuntoId, competencia,
                autenticado.id(), processar);

        Long alvo = resposta.envio().arquivoId() != null
                ? resposta.envio().arquivoId()
                : resposta.envio().arquivoExistenteId();
        if (alvo != null) {
            ContextoDeAuditoria.registro(alvo);
        }
        ContextoDeAuditoria.depois(resposta);
        return resposta;
    }
}