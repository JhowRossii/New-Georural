package br.com.fatec.georural.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// US#31. Criar exige os tres; editar manda so o que mudou.
public record UsuarioRequest(
        @NotBlank(message = "informe o nome")
        @Size(max = 120, message = "no maximo 120 caracteres")
        String nome,

        @NotBlank(message = "informe o e-mail")
        @Email(message = "informe um e-mail valido")
        @Size(max = 160, message = "no maximo 160 caracteres")
        String email,

        @NotNull(message = "escolha um perfil")
        Long perfilId) {
}