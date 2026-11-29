package br.com.fatec.georural.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

// Teto de 200 e na QUANTIDADE de arquivos, nao no tamanho de cada um:
// um pacote estadual do SICAR tem que continuar passando.
public record LoteRequest(
        @NotEmpty(message = "Informe pelo menos um arquivo.")
        @Size(max = 200, message = "No maximo 200 arquivos por lote.")
        List<Long> arquivoIds,

        Boolean encerrarAoFim) {

    public boolean encerrar() {
        return encerrarAoFim == null || encerrarAoFim;
    }
}