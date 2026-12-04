package br.com.fatec.georural.dto.response;

import java.time.Instant;

// US#31. status e 'S'/'N', nao booleano -- mesma convencao de
// con_situacao e vigente. convitePendente e null quando nao foi
// consultado no Keycloak.
public record UsuarioResponse(
        Long id,
        String nome,
        String email,
        Long perfilId,
        String perfilNome,
        String perfilFuncao,
        String status,
        Instant ultimoLogin,
        Boolean convitePendente) {

    public record PerfilResponse(Long id, String funcao, String nome, String descricao) {
    }

    public record DivergenciaResponse(Long usuarioId, String email, String tipo, String detalhe) {
    }
}