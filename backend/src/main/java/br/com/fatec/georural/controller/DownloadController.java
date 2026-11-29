package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.entity.Operacao;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.service.ExportacaoDeVersao;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.Locale;

// US#27. GET, mas auditado: o backlog lista download entre as acoes da
// trilha, e o enum Operacao ja tem DOWNLOAD -- com a operacao explicita
// o interceptador nao deduz API_ACCESS pelo metodo HTTP.
@RestController
@RequestMapping("/api/v1")
public class DownloadController {

    private final ExportacaoDeVersao exportacao;

    public DownloadController(ExportacaoDeVersao exportacao) {
        this.exportacao = exportacao;
    }

    @GetMapping("/versoes/{id}/download")
    @Auditavel(entidade = "VERSAO_RESULTADO", operacao = Operacao.DOWNLOAD)
    public ResponseEntity<StreamingResponseBody> baixar(
            @PathVariable Long id,
            @RequestParam(defaultValue = "CSV") String formato,
            @RequestParam(defaultValue = ",") String separador) {

        ExportacaoDeVersao.Versao versao = exportacao.exigirPublicada(id);
        String escolhido = formato.trim().toUpperCase(Locale.ROOT);
        char sep = separador.isEmpty() ? ',' : separador.charAt(0);

        String extensao;
        MediaType tipo;
        StreamingResponseBody corpo;

        switch (escolhido) {
            case "CSV" -> {
                extensao = "csv";
                tipo = MediaType.parseMediaType("text/csv; charset=UTF-8");
                corpo = saida -> exportacao.csv(id, sep, saida);
            }
            case "JSON" -> {
                extensao = "json";
                tipo = MediaType.APPLICATION_JSON;
                corpo = saida -> exportacao.json(id, versao, saida);
            }
            case "GEOJSON" -> {
                extensao = "geojson";
                tipo = MediaType.parseMediaType("application/geo+json");
                corpo = saida -> exportacao.geojson(id, versao, saida);
            }
            default -> throw new RegraDeNegocioException("Formato \"" + formato
                    + "\" nao existe. Os formatos sao CSV, JSON e GEOJSON.");
        }

        String nome = "georural-" + versao.indicador() + "-" + versao.competencia()
                + "-v" + versao.id() + "." + extensao;

        return ResponseEntity.ok()
                .contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nome + "\"")
                .body(corpo);
    }
}