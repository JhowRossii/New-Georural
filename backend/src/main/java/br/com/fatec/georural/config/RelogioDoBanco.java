package br.com.fatec.georural.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

// UM relogio para o pipeline, e ele e o do banco.
//
// O defeito que isto conserta: eta_iniciada_em tem DEFAULT
// SYS_EXTRACT_UTC(SYSTIMESTAMP), do servidor, e o fim era gravado com
// Instant.now(), da maquina. Os dois discordavam em ~102 segundos, e
// TODA etapa ficou com encerradaEm ANTES de iniciadaEm -- duracao
// negativa em toda rodada, desde o marco 2.
//
// O ck_eta_encerrada confere nulidade, nao ordem, entao passou batido.
// E a mesma licao dos gatilhos de area: duas fontes de verdade para
// valores que depois se subtraem nao e detalhe, e defeito.
@Component
public class RelogioDoBanco {

    private final JdbcTemplate jdbc;

    public RelogioDoBanco(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Instant agora() {
        Timestamp t = jdbc.queryForObject(
                "SELECT SYS_EXTRACT_UTC(SYSTIMESTAMP) FROM DUAL", Timestamp.class);
        return t == null ? Instant.now() : t.toInstant();
    }
}