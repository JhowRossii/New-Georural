package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.SaudeResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// US#30. Cada componente e medido de verdade, com o tempo que levou.
// Nada aqui devolve "UP" sem ter perguntado.
@Service
public class SaudeDaPlataforma {

    private final DataSource dataSource;
    private final RestClient http = RestClient.builder().build();

    private final String issuer;
    private final String airflowUrl;
    private final String arquivoOci;
    private final String namespace;

    private final Instant subiuEm = Instant.now();

    public SaudeDaPlataforma(
            DataSource dataSource,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuer,
            @Value("${georural.airflow.url:}") String airflowUrl,
            @Value("${georural.lake.oci-config-file:}") String arquivoOci,
            @Value("${georural.lake.namespace:}") String namespace) {

        this.dataSource = dataSource;
        this.issuer = issuer;
        this.airflowUrl = airflowUrl;
        this.arquivoOci = arquivoOci;
        this.namespace = namespace;
    }

    public SaudeResponse verificar() {
        List<SaudeResponse.Componente> componentes = new ArrayList<>();

        componentes.add(new SaudeResponse.Componente("API", "NO_AR", "No ar", 0L,
                "De pé há " + humano(Duration.between(subiuEm, Instant.now()))));

        componentes.add(medir("Banco de dados", () -> {
            try (Connection conexao = dataSource.getConnection()) {
                return conexao.isValid(2)
                        ? new Veredito("NO_AR", "No ar", "Oracle respondeu ao teste de validade.")
                        : new Veredito("FORA", "Fora do ar", "A conexão existe mas não está válida.");
            }
        }));

        componentes.add(medir("Data lake", () -> {
            if (arquivoOci.isBlank() || namespace.isBlank()) {
                return new Veredito("NAO_CONFIGURADO", "Não configurado",
                        "Faltam georural.lake.oci-config-file ou georural.lake.namespace.");
            }

            Path caminho = Path.of(arquivoOci.replace("${user.home}", System.getProperty("user.home")));

            return Files.isReadable(caminho)
                    ? new Veredito("NO_AR", "No ar", "Credencial presente para o namespace " + namespace + ".")
                    : new Veredito("FORA", "Fora do ar", "O arquivo de credencial do OCI não pode ser lido.");
        }));

        componentes.add(medir("Keycloak", () -> {
            if (issuer.isBlank()) {
                return new Veredito("NAO_CONFIGURADO", "Não configurado", "Sem issuer-uri definido.");
            }

            http.get().uri(issuer + "/.well-known/openid-configuration").retrieve().toBodilessEntity();
            return new Veredito("NO_AR", "No ar", "O emissor respondeu a configuração do realm.");
        }));

        componentes.add(medir("Airflow", () -> {
            if (airflowUrl.isBlank()) {
                return new Veredito("NAO_CONFIGURADO", "Não configurado",
                        "Defina georural.airflow.url para monitorar o agendador.");
            }

            http.get().uri(airflowUrl).retrieve().toBodilessEntity();
            return new Veredito("NO_AR", "No ar", "A interface do Airflow respondeu.");
        }));

        return new SaudeResponse(Instant.now(), componentes);
    }

    private record Veredito(String estado, String rotulo, String detalhe) {
    }

    @FunctionalInterface
    private interface Teste {
        Veredito executar() throws Exception;
    }

    // Componente que nao responde e componente fora do ar, nao erro 500
    // da tela de monitoramento.
    private SaudeResponse.Componente medir(String nome, Teste teste) {
        long inicio = System.nanoTime();

        try {
            Veredito v = teste.executar();
            return new SaudeResponse.Componente(nome, v.estado(), v.rotulo(),
                    (System.nanoTime() - inicio) / 1_000_000, v.detalhe());
        } catch (Exception excecao) {
            return new SaudeResponse.Componente(nome, "FORA", "Fora do ar",
                    (System.nanoTime() - inicio) / 1_000_000,
                    excecao.getClass().getSimpleName() + ": " + excecao.getMessage());
        }
    }

    private static String humano(Duration d) {
        long horas = d.toHours();
        return horas > 0 ? horas + "h " + d.toMinutesPart() + "min" : d.toMinutes() + "min";
    }
}