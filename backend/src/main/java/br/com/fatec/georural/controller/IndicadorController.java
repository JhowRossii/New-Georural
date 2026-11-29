package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.QualidadeResponse;
import br.com.fatec.georural.dto.response.ResultadoResponse;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.EtapaIndicador;
import br.com.fatec.georural.service.Indicadores;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// US#04 (calcular o IAE) e US#15 (conferir a qualidade e publicar).
@RestController
@RequestMapping("/api/v1")
public class IndicadorController {

    private final EtapaIndicador etapa;
    private final Indicadores indicadores;

    public IndicadorController(EtapaIndicador etapa, Indicadores indicadores) {
        this.etapa = etapa;
        this.indicadores = indicadores;
    }

    // As quatro camadas e rodadas vem explicitas porque o pacote do CAR
    // traz tres camadas e so uma e o imovel. Os nomes estao no
    // GET /rodadas/{rodada}/tratamento.
    @PostMapping("/rodadas/{rodada}/indicadores/iae")
    @Auditavel(entidade = "VERSAO_RESULTADO")
    public VersaoResponse calcularIae(@PathVariable String rodada,
                                      @RequestParam String camadaImovel,
                                      @RequestParam String rodadaEmbargo,
                                      @RequestParam String camadaEmbargo,
                                      @RequestParam String competencia,
                                      @AuthenticationPrincipal UsuarioAutenticado autenticado) {

        var versao = etapa.calcularIae(rodada, camadaImovel, rodadaEmbargo, camadaEmbargo,
                competencia, autenticado.id());
        ContextoDeAuditoria.depois(versao);
        return versao;
    }

    @GetMapping("/versoes")
    public Pagina<VersaoResponse> versoes() {
        return Pagina.unica(indicadores.versoes());
    }

    @GetMapping("/versoes/{id}")
    public VersaoResponse versao(@PathVariable Long id) {
        return indicadores.versao(id).orElseThrow(() ->
                new RegistroNaoEncontradoException("A versao", id));
    }

    @GetMapping("/versoes/{id}/resultados")
    public Pagina<ResultadoResponse> resultados(@PathVariable Long id) {
        return Pagina.unica(indicadores.resultados(id));
    }

    // US#15, primeira metade: conferir antes de publicar. Separada da
    // publicacao de proposito -- da para olhar o veredito sem se
    // comprometer, e a publicacao confere de novo antes de congelar.
    @GetMapping("/versoes/{id}/qualidade")
    public QualidadeResponse qualidade(@PathVariable Long id) {
        return indicadores.qualidade(id);
    }

    @PostMapping("/versoes/{id}/publicar")
    @Auditavel(entidade = "VERSAO_RESULTADO")
    public VersaoResponse publicar(@PathVariable Long id,
                                   @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        var versao = etapa.publicar(id, autenticado.id());
        ContextoDeAuditoria.depois(versao);
        return versao;
    }
}