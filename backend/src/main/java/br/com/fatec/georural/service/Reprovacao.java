package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.RegraDeValidacao;

import java.util.Map;

// Uma reprovacao, antes de virar linha na quarentena. O registro vem
// inteiro aqui; quem remove os campos sensiveis e o gravador, na
// fronteira com o banco.
public record Reprovacao(
        String camada,
        Integer linha,
        RegraDeValidacao regra,
        String campo,
        String valor,
        String motivo,
        String diagnostico,
        Map<String, String> registro) {

    public static Reprovacao daCamada(String camada, RegraDeValidacao regra, String motivo) {
        return new Reprovacao(camada, null, regra, null, null, motivo, null, null);
    }
}
