package br.com.fatec.georural.dto.response;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

// O envelope de toda lista da API. Decisao D2 do marco zero.
//
// Os nomes dos campos sao contrato e estao fixados aqui: itens, pagina
// (comecando em zero), tamanho, totalItens, totalPaginas, primeira,
// ultima. No projeto anterior a tela de quarentena lia "content" e a API
// devolvia "itens" -- ela nunca carregou uma vez na vida, e o motivo era
// esse e so esse.
public record Pagina<T>(
        List<T> itens,
        int pagina,
        int tamanho,
        long totalItens,
        int totalPaginas,
        boolean primeira,
        boolean ultima) {

    public static <E, T> Pagina<T> de(Page<E> pagina, Function<E, T> conversao) {
        return new Pagina<>(
                pagina.getContent().stream().map(conversao).toList(),
                pagina.getNumber(),
                pagina.getSize(),
                pagina.getTotalElements(),
                pagina.getTotalPages(),
                pagina.isFirst(),
                pagina.isLast());
    }

    // Lista que nao pagina: catalogo pequeno, lido inteiro de uma vez.
    // Devolve o mesmo envelope de proposito -- endpoint de lista que
    // devolve array nu vira excecao, e excecao vira o proximo bug. Uma
    // pagina so, inclusive quando vazia, para o front nao precisar de
    // caso especial.
    public static <T> Pagina<T> unica(List<T> itens) {
        return new Pagina<>(itens, 0, itens.size(), itens.size(), 1, true, true);
    }
}
