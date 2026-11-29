package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.ArquivoBrutoDetalhe;
import br.com.fatec.georural.dto.response.ItemDoPacoteResumo;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.QuarentenaResumo;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Operacao;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.AcervoService;
import br.com.fatec.georural.service.ArmazenamentoDeObjetos;
import br.com.fatec.georural.service.Ingestao;
import br.com.fatec.georural.service.Inventario;
import br.com.fatec.georural.service.QuarentenaService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;

// O detalhe de um arquivo do acervo. US#03.2, com a trajetoria da US#33.
//
// Fora do prefixo de conjunto de proposito: o arquivo tem id proprio, e
// a tela de detalhe e alcancada por link direto, de uma busca ou de um
// registro de auditoria. Exigir o conjunto na rota obrigaria quem tem
// so o id do arquivo a descobrir o conjunto antes de poder ver o
// arquivo.
@RestController
@RequestMapping("/api/v1/arquivos")
public class AcervoController {

    private final AcervoService acervo;
    private final Ingestao ingestao;
    private final Inventario inventario;
    private final QuarentenaService quarentena;
    private final ArmazenamentoDeObjetos armazenamento;

    public AcervoController(AcervoService acervo, Ingestao ingestao, Inventario inventario,
                            QuarentenaService quarentena, ArmazenamentoDeObjetos armazenamento) {
        this.acervo = acervo;
        this.ingestao = ingestao;
        this.inventario = inventario;
        this.quarentena = quarentena;
        this.armazenamento = armazenamento;
    }

    @GetMapping("/{id}")
    public ArquivoBrutoDetalhe detalhar(@PathVariable Long id) {
        return acervo.detalhar(id);
    }

    // US#02 e US#20 -- baixar o arquivo exatamente como ele chegou.
    //
    // GET, mas auditado: baixar dado e acao que a trilha registra, e o
    // enum Operacao ja tem DOWNLOAD. Com a operacao explicita o
    // interceptador nao deduz API_ACCESS pelo metodo HTTP.
    //
    // Sempre da zona BRUTA: o original e imutavel e nunca sai de la,
    // mesmo depois de o arquivo ter sido tratado e publicado. E por isso
    // que ele serve de prova de que o calculo usou o que foi recebido.
    //
    // Transmitido, nao carregado: um pacote estadual do SICAR passa de
    // 1 GB e nao cabe na memoria do servidor.
    @GetMapping("/{id}/download")
    @Auditavel(entidade = "ARQUIVO_BRUTO", operacao = Operacao.DOWNLOAD)
    public ResponseEntity<StreamingResponseBody> baixar(@PathVariable Long id) {
        ArquivoBrutoDetalhe arquivo = acervo.detalhar(id);
        ContextoDeAuditoria.registro(id);

        StreamingResponseBody corpo = saida -> {
            // Quem chama fecha: deixar o fluxo aberto prende a conexao
            // no pool do Apache ate travar.
            try (InputStream entrada = armazenamento.abrir(Zona.BRUTA, arquivo.chaveObjeto())) {
                entrada.transferTo(saida);
            }
        };

        MediaType tipo = arquivo.tipoConteudo() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(arquivo.tipoConteudo());

        return ResponseEntity.ok()
                .contentType(tipo)
                .contentLength(arquivo.tamanhoBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + arquivo.nomeOriginal() + "\"")
                .body(corpo);
    }

    // US#03.3 -- manda o arquivo para processamento SEM reenviar bytes.
    // O arquivo ja esta na zona bruta; o que falta e uma rodada que diga
    // as etapas seguintes qual objeto ler.
    //
    // Chamar duas vezes e inofensivo: a rodada tem identificador
    // deterministico e a ingestao nao repete tentativa que ja concluiu.
    @PostMapping("/{id}/processar")
    @Auditavel(entidade = "EXECUCAO_PIPELINE")
    public RodadaResponse processar(@PathVariable Long id,
                                    @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        // O inventario roda ANTES e FORA da transacao da rodada: varrer
        // um pacote estadual leva minutos, e nenhuma conexao do banco
        // pode ficar presa durante isso. Na segunda chamada ele nao baixa
        // nada -- o arquivo e imutavel, logo o inventario dele tambem.
        var resumo = inventario.garantir(id);

        RodadaResponse estado = ingestao.garantir(id, autenticado.id(), resumo);
        ContextoDeAuditoria.registro(id);
        ContextoDeAuditoria.depois(estado);
        return estado;
    }

    // US#08.6 -- tudo que este arquivo ja teve separado em quarentena,
    // de qualquer rodada.
    @GetMapping("/{id}/quarentena")
    public Pagina<QuarentenaResumo> quarentena(@PathVariable Long id,
                                               @RequestParam(required = false) Integer pagina,
                                               @RequestParam(required = false) Integer tamanho) {
        return quarentena.doArquivo(id, pagina, tamanho);
    }

    // US#02.4 -- o que veio dentro do pacote. Paginado porque um pacote
    // estadual do SICAR passa de mil arquivos.
    @GetMapping("/{id}/conteudo")
    public Pagina<ItemDoPacoteResumo> conteudo(@PathVariable Long id,
                                               @RequestParam(required = false) Integer pagina,
                                               @RequestParam(required = false) Integer tamanho) {
        return acervo.conteudo(id, pagina, tamanho);
    }
}