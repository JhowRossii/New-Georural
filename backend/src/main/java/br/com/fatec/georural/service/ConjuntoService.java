package br.com.fatec.georural.service;

import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.ConjuntoRequest;
import br.com.fatec.georural.dto.response.ConjuntoResponse;
import br.com.fatec.georural.entity.ConjuntoDados;
import br.com.fatec.georural.entity.FonteDoDado;
import br.com.fatec.georural.entity.FormaEntrada;
import br.com.fatec.georural.entity.SituacaoConjunto;
import br.com.fatec.georural.entity.TipoConjunto;
import br.com.fatec.georural.entity.Usuario;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.ConjuntoDadosRepository;
import br.com.fatec.georural.repository.FonteDoDadoRepository;
import br.com.fatec.georural.repository.TipoConjuntoRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ConjuntoService {

    private final ConjuntoDadosRepository conjuntos;
    private final FonteDoDadoRepository fontes;
    private final TipoConjuntoRepository tipos;
    private final UsuarioRepository usuarios;

    public ConjuntoService(ConjuntoDadosRepository conjuntos, FonteDoDadoRepository fontes,
                           TipoConjuntoRepository tipos, UsuarioRepository usuarios) {
        this.conjuntos = conjuntos;
        this.fontes = fontes;
        this.tipos = tipos;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<ConjuntoResponse> listar() {
        return conjuntos.listarCompleto().stream().map(ConjuntoResponse::de).toList();
    }

    @Transactional
    public ConjuntoResponse cadastrar(ConjuntoRequest pedido, Long usuarioId) {
        FonteDoDado fonte = fontes.findById(pedido.fonteId())
                .orElseThrow(() -> new RegistroNaoEncontradoException("A fonte", pedido.fonteId()));

        if (!fonte.ativa()) {
            throw new RegraDeNegocioException(
                    "A fonte \"" + fonte.getNome() + "\" esta desativada. "
                    + "Reative-a antes de cadastrar conjuntos nela.");
        }

        TipoConjunto tipo = tipos.findById(pedido.tipoId())
                .orElseThrow(() -> new RegistroNaoEncontradoException(
                        "O tipo de camada", pedido.tipoId()));

        // Antecipa uk_conjunto_fonte_tipo com uma frase que explica o
        // porque, em vez do ORA-00001 que o banco devolveria.
        if (conjuntos.existsByFonteIdAndTipoId(fonte.getId(), tipo.getId())) {
            throw new RegraDeNegocioException(
                    "A fonte " + fonte.getSigla() + " ja tem um conjunto de "
                    + tipo.getNome() + ". Um conjunto e o par fonte mais tipo, "
                    + "entao esse par so existe uma vez.");
        }

        conferirEntrada(pedido);

        Usuario responsavel = usuarios.getReferenceById(usuarioId);

        ConjuntoDados conjunto = new ConjuntoDados(fonte, tipo, responsavel,
                pedido.nome().trim(), textoOuNulo(pedido.descricao()), pedido.srs(),
                pedido.cobertura(), pedido.periodicidade(), pedido.formaEntrada(),
                enderecoOuNulo(pedido), pedido.apiFormato());

        conjuntos.save(conjunto);

        ConjuntoResponse resposta = ConjuntoResponse.de(conjunto);
        ContextoDeAuditoria.registro(conjunto.getId());
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    @Transactional
    public ConjuntoResponse editar(Long id, ConjuntoRequest pedido) {
        ConjuntoDados conjunto = buscar(id);

        if (!conjunto.getSituacao().editavel()) {
            throw new RegraDeNegocioException(
                    "Conjunto arquivado nao pode ser editado. Reative-o antes de alterar.");
        }

        // Fonte e tipo formam a identidade do conjunto: trocar um deles
        // seria criar outro conjunto por cima deste, e a trilha de
        // tudo que ja foi ingerido apontaria para a origem errada.
        if (!conjunto.getFonte().getId().equals(pedido.fonteId())
                || !conjunto.getTipo().getId().equals(pedido.tipoId())) {
            throw new RegraDeNegocioException(
                    "A fonte e o tipo de um conjunto nao mudam depois de criado. "
                    + "Cadastre outro conjunto.");
        }

        conferirEntrada(pedido);

        ContextoDeAuditoria.registro(id);
        ContextoDeAuditoria.antes(ConjuntoResponse.de(conjunto));

        conjunto.alterar(pedido.nome().trim(), textoOuNulo(pedido.descricao()), pedido.srs(),
                pedido.cobertura(), pedido.periodicidade(), pedido.formaEntrada(),
                enderecoOuNulo(pedido), pedido.apiFormato());

        ConjuntoResponse resposta = ConjuntoResponse.de(conjunto);
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    @Transactional
    public ConjuntoResponse alterarSituacao(Long id, SituacaoConjunto destino) {
        ConjuntoDados conjunto = buscar(id);

        ContextoDeAuditoria.registro(id);
        ContextoDeAuditoria.antes(ConjuntoResponse.de(conjunto));

        // A regra de transicao vive no enum, no dominio. Aqui so
        // traduzimos a recusa para uma frase que a tela possa mostrar.
        if (!conjunto.getSituacao().aceita(destino)) {
            throw new RegraDeNegocioException(
                    "Um conjunto em " + nomeAmigavel(conjunto.getSituacao())
                    + " nao pode passar para " + nomeAmigavel(destino) + ".");
        }

        conjunto.moverPara(destino);

        ConjuntoResponse resposta = ConjuntoResponse.de(conjunto);
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    private ConjuntoDados buscar(Long id) {
        return conjuntos.buscarCompleto(id)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O conjunto", id));
    }

    // Espelha ck_con_entrada_coerente, da V007, para que a recusa venha
    // com explicacao em vez de ORA-02290.
    private static void conferirEntrada(ConjuntoRequest pedido) {
        if (pedido.formaEntrada() != FormaEntrada.UPLOAD) {
            ValidadorDeEndereco.conferir(pedido.apiEndpoint(), "endereco da API");

            if (pedido.apiFormato() == null) {
                throw new RegraDeNegocioException(
                        "Informe o formato que a API devolve.");
            }
        }
    }

    private static String enderecoOuNulo(ConjuntoRequest pedido) {
        return pedido.formaEntrada() == FormaEntrada.UPLOAD
                ? null
                : pedido.apiEndpoint().trim();
    }

    private static String textoOuNulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private static String nomeAmigavel(SituacaoConjunto situacao) {
        return switch (situacao) {
            case ATIVO -> "uso";
            case ARQUIVADO -> "arquivado";
        };
    }
}
