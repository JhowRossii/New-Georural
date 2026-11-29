package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.config.CorrelacaoFilter;
import br.com.fatec.georural.dto.response.ArquivoBrutoResumo;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.RespostaDoEnvio;
import br.com.fatec.georural.dto.response.ResultadoDoEnvio;
import br.com.fatec.georural.dto.response.SituacaoEnvio;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.AcervoService;
import br.com.fatec.georural.service.ArquivoEnviado;
import br.com.fatec.georural.service.RecebimentoDeArquivos;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

// Entrada manual de arquivo na plataforma. US#02, com o desfecho por
// arquivo da US#34.
//
// Responde 200 mesmo quando nenhum arquivo e aceito. O status HTTP diz
// se o PEDIDO foi atendido; quem diz o que aconteceu com cada arquivo e
// o corpo. No projeto anterior um lote com um arquivo ruim voltava 400
// inteiro, e os nove bons tinham que ser reenviados junto.
@RestController
@RequestMapping("/api/v1/conjuntos/{conjuntoId}/arquivos")
public class ArquivoBrutoController {

    private static final String ENTIDADE = "ARQUIVO_BRUTO";

    private final RecebimentoDeArquivos recebimento;
    private final AcervoService acervo;

    public ArquivoBrutoController(RecebimentoDeArquivos recebimento, AcervoService acervo) {
        this.recebimento = recebimento;
        this.acervo = acervo;
    }

    // US#03.1 -- a lista do acervo deste conjunto, paginada de verdade.
    // Primeiro uso do envelope da M2.3 com mais de uma pagina possivel.
    @GetMapping
    public Pagina<ArquivoBrutoResumo> listar(@PathVariable Long conjuntoId,
                                             @RequestParam(required = false) String competencia,
                                             @RequestParam(required = false) Integer pagina,
                                             @RequestParam(required = false) Integer tamanho) {
        return acervo.listar(conjuntoId, competencia, pagina, tamanho);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Auditavel(entidade = ENTIDADE)
    public RespostaDoEnvio enviar(
            @PathVariable Long conjuntoId,
            @RequestParam(required = false) String competencia,
            @RequestParam(name = "arquivos", required = false) List<MultipartFile> arquivos,
            @AuthenticationPrincipal UsuarioAutenticado autenticado) {

        if (arquivos == null || arquivos.isEmpty()) {
            throw new RegraDeNegocioException(
                    "Nenhum arquivo chegou no pedido. Envie as partes com o nome \"arquivos\".");
        }

        // Conjunto e competencia valem para o pedido inteiro: se estao
        // errados, nada e recebido e o erro sai com status proprio.
        var envio = recebimento.abrir(conjuntoId, competencia, autenticado.id());

        List<ResultadoDoEnvio> resultados = new ArrayList<>(arquivos.size());
        for (MultipartFile parte : arquivos) {
            resultados.add(receber(envio, parte));
        }

        var resposta = RespostaDoEnvio.de(MDC.get(CorrelacaoFilter.CHAVE_MDC), conjuntoId,
                envio.conjuntoNome(), envio.competencia(), resultados);

        anotarNaAuditoria(resposta, resultados);
        return resposta;
    }

    private ResultadoDoEnvio receber(RecebimentoDeArquivos.Envio envio, MultipartFile parte) {
        String nome = parte.getOriginalFilename() == null ? "sem-nome" : parte.getOriginalFilename();

        // O stream e fechado aqui porque foi aberto aqui. O servico le
        // ate o fim e nao sabe de onde veio.
        try (InputStream conteudo = parte.getInputStream()) {
            return recebimento.receber(envio, new ArquivoEnviado(
                    nome, parte.getContentType(), parte.getSize(), conteudo));
        } catch (IOException falha) {
            return ResultadoDoEnvio.recusado(nome, SituacaoEnvio.ERRO,
                    "Nao foi possivel ler este arquivo do pedido.");
        }
    }

    // So o resumo vai para a auditoria. A lista inteira de um lote de mil
    // arquivos nao ajuda o auditor e ainda arrisca o insert do CLOB.
    private static void anotarNaAuditoria(RespostaDoEnvio resposta, List<ResultadoDoEnvio> resultados) {
        var resumo = new LinkedHashMap<String, Object>();
        resumo.put("competencia", resposta.competencia());
        resumo.put("total", resposta.total());
        resumo.put("porSituacao", resposta.porSituacao());
        ContextoDeAuditoria.depois(resumo);

        // Um arquivo so: a linha da auditoria aponta direto para ele.
        var aceitos = resultados.stream()
                .filter(resultado -> resultado.situacao() == SituacaoEnvio.ACEITO)
                .toList();
        if (aceitos.size() == 1) {
            ContextoDeAuditoria.registro(aceitos.getFirst().arquivoId());
        }
    }
}
