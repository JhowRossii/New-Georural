package br.com.fatec.georural.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

// US#14. A versao nao vem no pedido: quem decide e o banco, somando um
// a maior versao que ja existe para o indicador. Deixar o cliente
// escolher abriria espaco para buraco e para colisao.
public record RegraRequest(
        @NotBlank(message = "Informe o indicador.")
        @Size(max = 10)
        String indicador,

        @NotBlank(message = "Descreva o que esta regra calcula.")
        @Size(max = 400)
        String descricao,

        LocalDate vigenteDe,

        @Valid
        List<ParametroRequest> parametros) {

    public record ParametroRequest(
            @NotBlank(message = "Informe a chave do parametro.")
            @Size(max = 60)
            String chave,

            @NotNull(message = "Informe o valor do parametro.")
            @Size(max = 200)
            String valor,

            @Size(max = 20)
            String unidade,

            @NotBlank(message = "Explique o que o parametro quer dizer.")
            @Size(max = 400)
            String descricao) {
    }
}