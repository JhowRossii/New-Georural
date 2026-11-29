package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.LimiteResponse;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.TratamentoResumo;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.Geometrias;
import br.com.fatec.georural.service.Rodadas;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#32 e US#09: o que o tratamento produziu, e o limite de recorte.
@RestController
@RequestMapping("/api/v1")
public class TratamentoController {

    private final Rodadas rodadas;
    private final Geometrias geometrias;

    public TratamentoController(Rodadas rodadas, Geometrias geometrias) {
        this.rodadas = rodadas;
        this.geometrias = geometrias;
    }

    @GetMapping("/rodadas/{rodada}/tratamento")
    public TratamentoResumo tratamento(@PathVariable String rodada) {
        var execucao = rodadas.exigir(rodada);
        return new TratamentoResumo(rodada,
                geometrias.camadas(execucao.getId()),
                geometrias.transformacoes(execucao.getId()));
    }

    @GetMapping("/limites")
    public Pagina<LimiteResponse> limites() {
        return Pagina.unica(geometrias.limites());
    }

    // US#09: o limite do Parana nasce de dissolver os municipios do
    // IBGE que esta rodada acabou de gravar na zona tratada. O recorte
    // nao vem de um arquivo a parte nem de coordenada no codigo: vem do
    // dado oficial que passou pelo mesmo pipeline de todo mundo.
    @PostMapping("/rodadas/{rodada}/limite")
    @Auditavel(entidade = "LIMITE_RECORTE")
    public LimiteResponse construir(@PathVariable String rodada,
                                    @RequestParam String codigo,
                                    @RequestParam String nome,
                                    @AuthenticationPrincipal UsuarioAutenticado autenticado) {

        var execucao = rodadas.exigir(rodada);
        geometrias.construirLimite(codigo.trim().toUpperCase(java.util.Locale.ROOT),
                nome.trim(), execucao.getId(), execucao.getArquivo().getId(), autenticado.id());

        var limite = geometrias.limite(codigo.trim().toUpperCase(java.util.Locale.ROOT))
                .orElseThrow(() -> new RegraDeNegocioException(
                        "O limite foi construido mas nao voltou do banco."));
        ContextoDeAuditoria.depois(limite);
        return limite;
    }
}