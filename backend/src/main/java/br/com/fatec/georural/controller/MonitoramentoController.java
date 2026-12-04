package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.DesempenhoResponse;
import br.com.fatec.georural.dto.response.ErrosResponse;
import br.com.fatec.georural.dto.response.RecursosResponse;
import br.com.fatec.georural.dto.response.SaudeResponse;
import br.com.fatec.georural.service.RecursosDaPlataforma;
import br.com.fatec.georural.service.RegistroDeRequisicoes;
import br.com.fatec.georural.service.SaudeDaPlataforma;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneOffset;

// US#30. As quatro rotas sao lidas em paralelo pela tela, com
// Promise.allSettled: uma que falhe nao derruba as outras.
@RestController
@RequestMapping("/api/v1/monitoramento")
public class MonitoramentoController {

    private final SaudeDaPlataforma saude;
    private final RecursosDaPlataforma recursos;
    private final RegistroDeRequisicoes registro;

    public MonitoramentoController(SaudeDaPlataforma saude, RecursosDaPlataforma recursos,
                                   RegistroDeRequisicoes registro) {
        this.saude = saude;
        this.recursos = recursos;
        this.registro = registro;
    }

    @GetMapping("/saude")
    public SaudeResponse saude() {
        return saude.verificar();
    }

    @GetMapping("/recursos")
    public RecursosResponse recursos() {
        return recursos.medir();
    }

    @GetMapping("/desempenho")
    public DesempenhoResponse desempenho() {
        return registro.desempenho();
    }

    @GetMapping("/erros")
    public ErrosResponse erros(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(defaultValue = "500") int limite,
            @RequestParam(defaultValue = "0") int deslocamento) {

        return registro.erros(
                de == null ? null : de.atStartOfDay(ZoneOffset.UTC).toInstant(),
                ate == null ? null : ate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
                Math.min(limite, 500),
                deslocamento);
    }
}