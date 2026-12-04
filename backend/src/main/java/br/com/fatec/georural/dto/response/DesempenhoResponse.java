package br.com.fatec.georural.dto.response;

import java.util.List;

// US#30. limiteSegundos e o alvo do slide 8: consulta usual em ate 3s.
public record DesempenhoResponse(int limiteSegundos, List<Rota> rotas) {

    public record Rota(String metodo, String rota, long chamadas, long erros,
                       long mediaMs, long maximoMs) {
    }
}