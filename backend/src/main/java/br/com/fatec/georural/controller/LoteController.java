package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.LoteRequest;
import br.com.fatec.georural.dto.response.ArquivoPendente;
import br.com.fatec.georural.dto.response.LoteResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.LoteDeProcessamento;
import br.com.fatec.georural.service.Pendencias;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// US#34.04 e US#10. Fora de /arquivos de proposito: o lote nao e sobre
// UM arquivo, e chamar POST /arquivos/{id}/processar numa lista
// obrigaria a tela a dar N chamadas e a juntar N respostas na mao.
@RestController
@RequestMapping("/api/v1/lotes")
public class LoteController {

    private final LoteDeProcessamento lote;
    private final Pendencias pendencias;

    public LoteController(LoteDeProcessamento lote, Pendencias pendencias) {
        this.lote = lote;
        this.pendencias = pendencias;
    }

    // US#10 -- e esta rota que a varredura do Airflow consulta as 5h.
    // Leitura pura: nao abre rodada, nao muda nada.
    @GetMapping("/pendentes")
    public List<ArquivoPendente> pendentes(@RequestParam(required = false) Long conjunto,
                                           @RequestParam(required = false) Integer limite) {
        return pendencias.pendentes(conjunto, limite);
    }

    @PostMapping("/processar")
    @Auditavel(entidade = "EXECUCAO_PIPELINE")
    public LoteResponse processar(@Valid @RequestBody LoteRequest pedido,
                                  @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        LoteResponse resposta = lote.processar(pedido.arquivoIds(),
                autenticado.id(), pedido.encerrar());
        ContextoDeAuditoria.depois(resposta);
        return resposta;
    }
}