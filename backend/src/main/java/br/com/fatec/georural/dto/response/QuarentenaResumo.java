package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.util.Map;

// Uma linha da tela de quarentena.
//
// regraFrase vem junto do codigo porque a tela precisa das duas coisas:
// o codigo para agrupar e filtrar, a frase para o usuario ler. Deixar a
// traducao no front duplicaria o dominio em dois lugares -- foi o que
// aconteceu com a matriz de permissao no projeto anterior.
public record QuarentenaResumo(
        Long id,
        String camada,
        Integer linha,
        String regra,
        String regraFrase,
        String campo,
        String valor,
        String motivo,
        String diagnostico,
        Map<String, Object> registro,
        Instant detectadoEm) {
}
