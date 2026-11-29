package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.ArquivoBrutoDetalhe;
import br.com.fatec.georural.dto.response.ItemDoPacoteResumo;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.QuarentenaResumo;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.AcervoService;
import br.com.fatec.georural.service.Ingestao;
import br.com.fatec.georural.service.Inventario;
import br.com.fatec.georural.service.QuarentenaService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

    public AcervoController(AcervoService acervo, Ingestao ingestao, Inventario inventario,
                            QuarentenaService quarentena) {
        this.acervo = acervo;
        this.ingestao = ingestao;
        this.inventario = inventario;
        this.quarentena = quarentena;
    }

    @GetMapping("/{id}")
    public ArquivoBrutoDetalhe detalhar(@PathVariable Long id) {
        return acervo.detalhar(id);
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
