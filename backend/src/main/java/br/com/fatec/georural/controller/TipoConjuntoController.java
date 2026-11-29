package br.com.fatec.georural.controller;

import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.TipoConjuntoResponse;
import br.com.fatec.georural.repository.TipoConjuntoRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


// As dez camadas previstas no desafio, como estao no banco. Existe
// porque a lista nao pode viver chumbada no front: a do projeto
// anterior tinha tres codigos que ja nao batiam com a tabela, e o
// cadastro mandaria um tipo inexistente.
@RestController
@RequestMapping("/api/v1/tipos-conjunto")
public class TipoConjuntoController {

    private final TipoConjuntoRepository tipos;

    public TipoConjuntoController(TipoConjuntoRepository tipos) {
        this.tipos = tipos;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Pagina<TipoConjuntoResponse> listar() {
        return Pagina.unica(tipos.findAllByOrderByNomeAsc().stream()
                .map(TipoConjuntoResponse::de)
                .toList());
    }
}
