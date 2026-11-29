package br.com.fatec.georural.dto.response;

import java.time.Instant;

public record LimiteResponse(
        String codigo,
        String nome,
        Double areaHa,
        int feicoes,
        Instant criadoEm) {
}