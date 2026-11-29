package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.ResumoOperacaoResponse;
import br.com.fatec.georural.dto.response.RodadaResumo;
import br.com.fatec.georural.service.PainelDaOperacao;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#28. Duas rotas de leitura, as duas em /operacao para nao disputar
// com /rodadas/{rodada} -- "resumo" ali cairia no mesmo lugar que uma
// rodada chamada resumo.
@RestController
@RequestMapping("/api/v1/operacao")
public class PainelController {

    private final PainelDaOperacao painel;

    public PainelController(PainelDaOperacao painel) {
        this.painel = painel;
    }

    @GetMapping("/resumo")
    public ResumoOperacaoResponse resumo(@RequestParam(required = false) Long conjunto,
                                         @RequestParam(required = false) String de,
                                         @RequestParam(required = false) String ate) {
        return painel.resumo(conjunto, de, ate);
    }

    @GetMapping("/execucoes")
    public Pagina<RodadaResumo> execucoes(@RequestParam(required = false) Long conjunto,
                                          @RequestParam(required = false) String situacao,
                                          @RequestParam(required = false) String de,
                                          @RequestParam(required = false) String ate,
                                          @RequestParam(defaultValue = "0") int pagina,
                                          @RequestParam(defaultValue = "50") int tamanho) {
        return painel.execucoes(conjunto, situacao, de, ate, pagina, tamanho);
    }
}