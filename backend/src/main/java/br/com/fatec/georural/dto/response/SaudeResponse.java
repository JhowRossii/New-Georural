package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.List;

// US#30. estado e o codigo (a classe CSS sai dele); estadoRotulo e a
// palavra que a pessoa le.
public record SaudeResponse(Instant verificadoEm, List<Componente> componentes) {

    public record Componente(String nome, String estado, String estadoRotulo,
                             Long latenciaMs, String detalhe) {
    }
}