package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.List;

// US#30. total maior que limite significa resposta parcial, e a tela
// avisa. Por isso o total nao pode mentir.
public record ErrosResponse(long total, int limite, List<Erro> erros) {

    public record Erro(long id, Instant dataHora, String mensagem, String excecao,
                       String metodo, String rota, int status) {
    }
}