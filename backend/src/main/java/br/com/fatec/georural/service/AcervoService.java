package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.ArquivoBrutoDetalhe;
import br.com.fatec.georural.dto.response.ArquivoBrutoResumo;
import br.com.fatec.georural.dto.response.ItemDoPacoteResumo;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ConjuntoDadosRepository;
import br.com.fatec.georural.repository.ItemDoPacoteRepository;
import br.com.fatec.georural.repository.MovimentacaoZonaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Consulta do acervo. US#03.1 e US#03.2, com a trajetoria da US#33, e o
// conteudo do pacote da US#02.4.
@Service
public class AcervoService {

    private static final int TAMANHO_PADRAO = 20;
    private static final int TAMANHO_MAXIMO = 200;

    private final ArquivoBrutoRepository arquivos;
    private final MovimentacaoZonaRepository movimentacoes;
    private final ConjuntoDadosRepository conjuntos;
    private final ItemDoPacoteRepository itens;

    public AcervoService(ArquivoBrutoRepository arquivos,
                         MovimentacaoZonaRepository movimentacoes,
                         ConjuntoDadosRepository conjuntos,
                         ItemDoPacoteRepository itens) {
        this.arquivos = arquivos;
        this.movimentacoes = movimentacoes;
        this.conjuntos = conjuntos;
        this.itens = itens;
    }

    @Transactional(readOnly = true)
    public Pagina<ArquivoBrutoResumo> listar(Long conjuntoId, String competencia,
                                             Integer pagina, Integer tamanho) {

        // Conjunto inexistente devolve 404, nao pagina vazia: pagina vazia
        // diria "esse conjunto nao recebeu arquivo", que e outra coisa.
        if (!conjuntos.existsById(conjuntoId)) {
            throw new RegistroNaoEncontradoException("O conjunto", conjuntoId);
        }

        var pedido = PageRequest.of(
                pagina == null || pagina < 0 ? 0 : pagina,
                tamanhoValido(tamanho),
                Sort.by(Sort.Direction.DESC, "recebidoEm"));

        String filtro = competencia == null || competencia.isBlank() ? null : competencia.trim();

        Page<ArquivoBruto> encontrados = filtro == null
                ? arquivos.findByConjunto_Id(conjuntoId, pedido)
                : arquivos.findByConjunto_IdAndCompetencia(conjuntoId, filtro, pedido);

        return Pagina.de(encontrados, ArquivoBrutoResumo::de);
    }

    @Transactional(readOnly = true)
    public ArquivoBrutoDetalhe detalhar(Long id) {
        ArquivoBruto arquivo = arquivos.findById(id)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O arquivo", id));

        // A fonte e o tipo do conjunto carregam aqui, dentro da transacao.
        // Sao duas consultas a mais para UM detalhe, e vale: coloca-las no
        // EntityGraph da lista encareceria toda pagina por um dado que a
        // lista nem mostra.
        return ArquivoBrutoDetalhe.de(arquivo,
                movimentacoes.findByArquivo_IdOrderByOcorridoEmAsc(id));
    }

    // O conteudo do pacote, paginado. Um pacote estadual passa de mil
    // itens, e devolver tudo de uma vez travaria a tela.
    @Transactional(readOnly = true)
    public Pagina<ItemDoPacoteResumo> conteudo(Long arquivoId, Integer pagina, Integer tamanho) {
        if (!arquivos.existsById(arquivoId)) {
            throw new RegistroNaoEncontradoException("O arquivo", arquivoId);
        }

        var pedido = PageRequest.of(
                pagina == null || pagina < 0 ? 0 : pagina,
                tamanhoValido(tamanho),
                Sort.by(Sort.Direction.ASC, "nivel", "caminho"));

        return Pagina.de(itens.findByArquivo_Id(arquivoId, pedido), ItemDoPacoteResumo::de);
    }

    // Tamanho fora da faixa e aparado em silencio, nao recusado: pedir
    // mil linhas nao e erro de quem chama, e um 400 aqui so atrapalharia.
    private static int tamanhoValido(Integer tamanho) {
        if (tamanho == null || tamanho < 1) {
            return TAMANHO_PADRAO;
        }
        return Math.min(tamanho, TAMANHO_MAXIMO);
    }
}
