package br.com.fatec.georural.service;

import br.com.fatec.georural.exception.RegraDeNegocioException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

// Confere a forma do endereco. Nao resolve DNS: resolver aqui nao
// protegeria nada, porque o nome pode apontar para outro lugar na hora
// em que o endereco for realmente buscado. A conferencia de destino
// fica no TestadorDeApi, no momento da busca.
public final class ValidadorDeEndereco {

    private static final Set<String> ESQUEMAS = Set.of("http", "https");
    private static final int LIMITE = 500;

    private ValidadorDeEndereco() {
    }

    public static URI conferir(String endereco, String campo) {
        if (endereco == null || endereco.isBlank()) {
            throw new RegraDeNegocioException("Informe o " + campo + ".");
        }

        if (endereco.length() > LIMITE) {
            throw new RegraDeNegocioException(
                    "O " + campo + " passa de " + LIMITE + " caracteres.");
        }

        URI uri;
        try {
            uri = new URI(endereco.trim());
        } catch (URISyntaxException erro) {
            throw new RegraDeNegocioException(
                    "O " + campo + " nao e um endereco valido.");
        }

        if (uri.getScheme() == null
                || !ESQUEMAS.contains(uri.getScheme().toLowerCase())) {
            throw new RegraDeNegocioException(
                    "O " + campo + " precisa comecar com http:// ou https://.");
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new RegraDeNegocioException(
                    "O " + campo + " nao tem endereco de servidor.");
        }

        // Credencial embutida ficaria gravada em texto puro na tabela e
        // apareceria em toda listagem do catalogo.
        if (uri.getUserInfo() != null) {
            throw new RegraDeNegocioException(
                    "Nao coloque usuario e senha no " + campo + ".");
        }

        return uri;
    }
}
