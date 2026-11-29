package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.TesteApiResponse;
import br.com.fatec.georural.entity.FormatoApi;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Confere se o endereco informado responde, antes de salvar o
// conjunto. O valor disto e descobrir endereco errado agora, com
// alguem olhando a tela, em vez de as cinco da manha numa varredura
// que falhou sozinha.
//
// ATENCAO: aqui o servidor busca uma URL que um usuario digitou. Sem
// trava, isso vira uma porta para varrer a rede interna por dentro --
// o servidor alcanca o banco, o Keycloak e a rede do laboratorio, e o
// navegador de quem digitou nao alcanca. Por isso:
//   1. so http e https;
//   2. o nome e resolvido e o destino tem que ser endereco publico;
//   3. redirecionamento nao e seguido, senao o passo 2 seria contornado
//      com um 302 para 127.0.0.1;
//   4. tempo limite curto, para nao prender a thread;
//   5. le so o inicio da resposta, para um arquivo de 2 GB nao virar
//      memoria.
@Service
public class TestadorDeApi {

    private static final Logger log = LoggerFactory.getLogger(TestadorDeApi.class);

    private static final Duration CONEXAO = Duration.ofSeconds(5);
    private static final Duration RESPOSTA = Duration.ofSeconds(10);
    private static final int AMOSTRA = 8 * 1024;

    // O que cada formato costuma devolver no content-type. Serve para
    // avisar, nao para barrar: servidor que manda
    // application/octet-stream para tudo existe e continua servindo.
    private static final Map<FormatoApi, List<String>> ESPERADO = Map.of(
            FormatoApi.GEOJSON, List.of("geo+json", "json"),
            FormatoApi.JSON, List.of("json"),
            FormatoApi.CSV, List.of("csv", "text/plain"),
            FormatoApi.WFS, List.of("xml", "gml"));

    private final HttpClient cliente = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(CONEXAO)
            .build();

    public TesteApiResponse testar(String endereco, FormatoApi formato) {
        URI uri = ValidadorDeEndereco.conferir(endereco, "endereco da API");
        exigirDestinoPublico(uri);

        HttpRequest requisicao = HttpRequest.newBuilder(uri)
                .timeout(RESPOSTA)
                .header("Accept", "*/*")
                .GET()
                .build();

        try {
            HttpResponse<InputStream> resposta =
                    cliente.send(requisicao, HttpResponse.BodyHandlers.ofInputStream());

            int lidos = amostrar(resposta);
            int status = resposta.statusCode();

            String tipo = resposta.headers().firstValue("content-type").orElse(null);

            if (status >= 300 && status < 400) {
                return new TesteApiResponse(false, status, tipo,
                        "O endereco respondeu " + status + " e manda seguir para outro lugar. "
                        + "Cadastre o endereco final, nao o que redireciona.");
            }

            if (status >= 400) {
                return new TesteApiResponse(false, status, tipo,
                        "O endereco respondeu " + status + ". Confira o caminho e se a fonte "
                        + "exige autenticacao.");
            }

            if (lidos == 0) {
                return new TesteApiResponse(false, status, tipo,
                        "O endereco respondeu " + status + ", mas nao devolveu conteudo nenhum.");
            }

            return veredito(status, tipo, formato);

        } catch (IOException falha) {
            log.warn("Teste de endereco falhou para {}: {}", uri.getHost(), falha.toString());
            return new TesteApiResponse(false, null, null,
                    "Nao foi possivel falar com o endereco: " + falha.getMessage());
        } catch (InterruptedException interrupcao) {
            Thread.currentThread().interrupt();
            return new TesteApiResponse(false, null, null,
                    "O teste foi interrompido antes de terminar.");
        }
    }

    private static TesteApiResponse veredito(int status, String tipo, FormatoApi formato) {
        String base = "O endereco respondeu " + status;

        if (tipo == null) {
            return new TesteApiResponse(true, status, null,
                    base + ", mas nao disse que tipo de conteudo devolveu.");
        }

        String normalizado = tipo.toLowerCase(Locale.ROOT);

        // Pagina HTML com status 200 e quase sempre tela de erro ou de
        // login servida no lugar do dado. Parece sucesso e nao e, entao
        // sai como falha: dar sinal verde aqui mandaria alguem cadastrar
        // um endereco que nunca vai trazer dado nenhum.
        if (normalizado.contains("html")) {
            return new TesteApiResponse(false, status, tipo,
                    base + ", mas devolveu uma pagina HTML em vez de dado. "
                    + "Costuma ser pagina de erro ou de login da propria fonte.");
        }

        boolean combina = ESPERADO.getOrDefault(formato, List.of()).stream()
                .anyMatch(normalizado::contains);

        // Formato diferente do declarado nao e falha: servidor que manda
        // application/octet-stream para tudo existe e serve dado bom. Passa
        // com a ressalva escrita, para quem cadastra decidir.
        return combina
                ? new TesteApiResponse(true, status, tipo,
                        base + " com " + tipo + ", que confere com o formato declarado.")
                : new TesteApiResponse(true, status, tipo,
                        base + " com " + tipo + ", que nao parece " + formato
                        + ". Confira se o formato declarado esta certo.");
    }

    private static int amostrar(HttpResponse<InputStream> resposta) throws IOException {
        try (InputStream corpo = resposta.body()) {
            return corpo.readNBytes(AMOSTRA).length;
        }
    }

    // Publico porque a ColetaPorApi (US#29) busca o MESMO endereco de
    // verdade. Duas copias desta trava divergiriam no dia em que uma
    // mudasse -- e a que ficasse para tras seria a porta aberta.
    public static void exigirDestinoPublico(URI uri) {
        InetAddress destino;
        try {
            destino = InetAddress.getByName(uri.getHost());
        } catch (UnknownHostException erro) {
            throw new RegraDeNegocioException(
                    "O servidor \"" + uri.getHost() + "\" nao foi encontrado. "
                    + "Confira se o endereco esta escrito certo.");
        }

        if (destino.isLoopbackAddress()
                || destino.isAnyLocalAddress()
                || destino.isLinkLocalAddress()
                || destino.isSiteLocalAddress()
                || destino.isMulticastAddress()) {
            log.warn("Teste de endereco recusado: {} resolve para {}, que e endereco interno.",
                    uri.getHost(), destino.getHostAddress());
            throw new RegraDeNegocioException(
                    "Esse endereco aponta para dentro da propria rede do servidor. "
                    + "Informe o endereco publico da fonte.");
        }
    }
}
