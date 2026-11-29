package br.com.fatec.georural.service;

import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.request.FonteRequest;
import br.com.fatec.georural.dto.response.FonteResponse;
import br.com.fatec.georural.entity.FonteDoDado;
import br.com.fatec.georural.entity.Usuario;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.FonteDoDadoRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FonteService {

    private final FonteDoDadoRepository fontes;
    private final UsuarioRepository usuarios;

    public FonteService(FonteDoDadoRepository fontes, UsuarioRepository usuarios) {
        this.fontes = fontes;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<FonteResponse> listar() {
        return fontes.listarComResponsavel().stream().map(FonteResponse::de).toList();
    }

    @Transactional
    public FonteResponse cadastrar(FonteRequest pedido, Long usuarioId) {
        String nome = pedido.nome().trim();

        if (fontes.existsByNomeIgnoreCase(nome)) {
            throw new RegraDeNegocioException(
                    "Ja existe uma fonte cadastrada com o nome \"" + nome + "\".");
        }

        Usuario responsavel = usuarios.getReferenceById(usuarioId);

        FonteDoDado fonte = new FonteDoDado(responsavel, nome,
                pedido.sigla().trim().toUpperCase(), pedido.esfera(), urlOuNulo(pedido.url()));

        fontes.save(fonte);

        FonteResponse resposta = FonteResponse.de(fonte);
        ContextoDeAuditoria.registro(fonte.getId());
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    @Transactional
    public FonteResponse editar(Long id, FonteRequest pedido) {
        FonteDoDado fonte = buscar(id);
        String nome = pedido.nome().trim();

        if (fontes.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw new RegraDeNegocioException(
                    "Ja existe outra fonte cadastrada com o nome \"" + nome + "\".");
        }

        // Retrato de antes montado enquanto a entidade ainda nao mudou.
        ContextoDeAuditoria.registro(id);
        ContextoDeAuditoria.antes(FonteResponse.de(fonte));

        fonte.alterar(nome, pedido.sigla().trim().toUpperCase(),
                pedido.esfera(), urlOuNulo(pedido.url()));

        FonteResponse resposta = FonteResponse.de(fonte);
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    @Transactional
    public FonteResponse alterarSituacao(Long id, boolean ativa) {
        FonteDoDado fonte = buscar(id);

        if (fonte.ativa() == ativa) {
            throw new RegraDeNegocioException(
                    "A fonte \"" + fonte.getNome() + "\" ja esta "
                    + (ativa ? "ativa" : "desativada") + ".");
        }

        ContextoDeAuditoria.registro(id);
        ContextoDeAuditoria.antes(FonteResponse.de(fonte));

        fonte.definirAtiva(ativa);

        FonteResponse resposta = FonteResponse.de(fonte);
        ContextoDeAuditoria.depois(resposta);

        return resposta;
    }

    private FonteDoDado buscar(Long id) {
        return fontes.buscarComResponsavel(id)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A fonte", id));
    }

    // A URL da fonte e so um link para pessoas: o sistema nunca busca
    // nada nela. Por isso confere a forma e para por ai.
    private static String urlOuNulo(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        return ValidadorDeEndereco.conferir(url, "endereco oficial").toString();
    }
}
