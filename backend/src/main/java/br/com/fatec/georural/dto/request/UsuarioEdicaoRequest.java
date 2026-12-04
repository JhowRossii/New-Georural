package br.com.fatec.georural.dto.request;

import jakarta.validation.constraints.Size;

// US#31. Os dois opcionais: o front manda so o campo que mudou, e
// nunca manda corpo vazio.
public record UsuarioEdicaoRequest(
        @Size(max = 120, message = "no maximo 120 caracteres") String nome,
        Long perfilId) {

    public boolean vazio() {
        return (nome == null || nome.isBlank()) && perfilId == null;
    }
}