package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.Zona;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

// Ida e volta de verdade contra o data lake: grava e le, conferindo que
// o que voltou e byte a byte o que subiu.
//
// Nao apaga no fim porque a conta nao tem permissao de remocao, o que e
// o desejado num acervo que serve de prova. Por isso a chave e fixa: a
// cada execucao o mesmo objeto e sobrescrito, em vez de acumular lixo.
//
// Nao roda no build normal -- o nome termina em IT, que o surefire nao
// inclui. Roda com -Dtest=ArmazenamentoOciIT.
@SpringBootTest
class ArmazenamentoOciIT {

    private static final String CHAVE = "_verificacao/ida-e-volta.txt";

    @Autowired
    ArmazenamentoDeObjetos armazenamento;

    @Test
    void gravaELe() throws Exception {
        Path origem = Files.createTempFile("georural-", ".txt");
        Files.writeString(origem, "verificacao do data lake em " + java.time.Instant.now());

        String hashLocal = sha256(Files.readAllBytes(origem));

        try {
            armazenamento.guardar(Zona.BRUTA, CHAVE, origem, "text/plain");

            byte[] devolvido;
            try (var fluxo = armazenamento.abrir(Zona.BRUTA, CHAVE)) {
                devolvido = fluxo.readAllBytes();
            }

            assertThat(sha256(devolvido))
                    .as("o que voltou do lake tem que ser byte a byte o que subiu")
                    .isEqualTo(hashLocal);
        } finally {
            Files.deleteIfExists(origem);
        }
    }

    private static String sha256(byte[] dados) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
    }
}
