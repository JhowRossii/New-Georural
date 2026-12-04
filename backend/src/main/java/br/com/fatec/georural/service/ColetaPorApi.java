package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.ColetaResponse;
import br.com.fatec.georural.dto.response.ItemDoLote;
import br.com.fatec.georural.dto.response.ResultadoDoEnvio;
import br.com.fatec.georural.entity.FormaEntrada;
import br.com.fatec.georural.entity.FormatoApi;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

// US#29 -- o conjunto busca o arquivo sozinho no endereco cadastrado.
//
// Esta e a US que obriga o pipeline a funcionar sem humano no circuito.
// Tres coisas que ela exige e onde cada uma esta resolvida:
//   idempotencia -> a chave (conjunto, competencia, hash) ja existia;
//                   coletar de novo com a fonte inalterada da DUPLICADO.
//   responsavel  -> usuarioId vem do token de quem chamou, inclusive da
//                   conta de maquina. No projeto anterior isto ia nulo,
//                   e foi o defeito que fez a US parecer pronta sem nunca
//                   ter funcionado.
//   agendamento  -> e do Airflow (US#10/US#11), que chama este endpoint.
//
// NAO e @Transactional: baixar um arquivo pode levar minutos e manter uma
// conexao do Oracle aberta durante um download e como o pool morre.
@Service
public class ColetaPorApi {

    private static final Logger log = LoggerFactory.getLogger(ColetaPorApi.class);

    private static final Duration CONEXAO = Duration.ofSeconds(10);
    private static final Duration RESPOSTA = Duration.ofMinutes(30);
    private static final int LIMITE_NOME = 150;

    // Mesma politica do TestadorDeApi: redirecionamento NAO e seguido.
    // Seguir aqui contornaria a conferencia de destino com um 302 para
    // 127.0.0.1 -- e, de qualquer modo, um endereco que redireciona nem
    // passa no teste do cadastro, entao ele nao deveria estar gravado.
    private final HttpClient cliente = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(CONEXAO)
            .build();

    private final JdbcTemplate jdbc;
    private final RecebimentoDeArquivos recebimento;
    private final LoteDeProcessamento lote;

    public ColetaPorApi(JdbcTemplate jdbc, RecebimentoDeArquivos recebimento,
                        LoteDeProcessamento lote) {
        this.jdbc = jdbc;
        this.recebimento = recebimento;
        this.lote = lote;
    }

    private record Alvo(String fonte, String nome, String formaEntrada, String endereco, String formato) {
    }

    public ColetaResponse coletar(Long conjuntoId, String competencia, Long usuarioId,
                                  boolean processar) {
        Alvo alvo = alvo(conjuntoId);
        FormatoApi formato = conferirCadastro(conjuntoId, alvo);

        URI uri = ValidadorDeEndereco.conferir(alvo.endereco(), "endereco da API do conjunto");
        TestadorDeApi.exigirDestinoPublico(uri);

        Path temporario = null;
        try {
            HttpRequest requisicao = HttpRequest.newBuilder(uri)
                    .timeout(RESPOSTA)
                    .header("Accept", "*/*")
                    .GET()
                    .build();

            HttpResponse<InputStream> resposta =
                    cliente.send(requisicao, HttpResponse.BodyHandlers.ofInputStream());

            int status = resposta.statusCode();
            String tipo = resposta.headers().firstValue("content-type").orElse(null);

            long bytes;
            temporario = Files.createTempFile("georural-coleta-", ".bin");
            try (InputStream corpo = resposta.body()) {
                // Vai direto para disco. Um GeoJSON estadual passa de 1 GB e
                // nao pode virar byte[] em memoria.
                bytes = Files.copy(corpo, temporario, StandardCopyOption.REPLACE_EXISTING);
            }

            recusarRespostaRuim(status, tipo, bytes);

            RecebimentoDeArquivos.Envio envio =
                    recebimento.abrir(conjuntoId, competencia, usuarioId);
            String nome = nomear(alvo, envio.competencia(), formato);

            ResultadoDoEnvio resultado;
            try (InputStream conteudo = Files.newInputStream(temporario)) {
                resultado = recebimento.receber(envio,
                        new ArquivoEnviado(nome, tipo, bytes, conteudo));
            }

            // So processa o que de fato entrou agora. Duplicado nao
            // reprocessa: o arquivo ja esta la e ja teve a sua rodada.
            ItemDoLote processamento = (processar && resultado.arquivoId() != null)
                    ? lote.umArquivo(resultado.arquivoId(), usuarioId, true)
                    : null;

            log.info("Coleta do conjunto {}: {} bytes de {}, desfecho {}.",
                    conjuntoId, bytes, uri.getHost(), resultado.situacao());

            return new ColetaResponse(conjuntoId, alvo.nome(), alvo.endereco(),
                    status, tipo, bytes, nome, resultado, processamento);

        } catch (IOException falha) {
            log.warn("Coleta do conjunto {} falhou em {}: {}",
                    conjuntoId, uri.getHost(), falha.toString());
            throw new RegraDeNegocioException(
                    "Nao foi possivel buscar o arquivo em " + uri.getHost()
                    + ": " + falha.getMessage());
        } catch (InterruptedException interrupcao) {
            Thread.currentThread().interrupt();
            throw new RegraDeNegocioException("A coleta foi interrompida antes de terminar.");
        } finally {
            apagar(temporario);
        }
    }

    private Alvo alvo(Long conjuntoId) {
        // JdbcTemplate e nao a entidade: sao quatro colunas de leitura e
        // nenhuma delas precisa do ciclo de vida do Hibernate.
        List<Alvo> achados = jdbc.query("""
                SELECT f.fon_sigla, c.con_nome, c.con_forma_entrada, c.con_api_endpoint, c.con_api_formato
                  FROM CONJUNTO_DADOS c JOIN FONTE_DO_DADO f ON f.fon_id = c.fon_id
                 WHERE c.con_id = ?
                """,
                (rs, i) -> new Alvo(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5)),
                conjuntoId);

        if (achados.isEmpty()) {
            throw new RegraDeNegocioException("O conjunto " + conjuntoId + " nao existe.");
        }
        return achados.get(0);
    }

    private static FormatoApi conferirCadastro(Long conjuntoId, Alvo alvo) {
        FormaEntrada forma = FormaEntrada.valueOf(alvo.formaEntrada());
        if (!forma.buscaSozinho()) {
            throw new RegraDeNegocioException(
                    "O conjunto " + conjuntoId + " recebe dado por " + forma
                    + ". Para buscar sozinho, a forma de entrada tem que ser API ou AMBOS.");
        }
        if (alvo.endereco() == null || alvo.endereco().isBlank()) {
            throw new RegraDeNegocioException(
                    "O conjunto " + conjuntoId + " esta marcado como " + forma
                    + " mas nao tem endereco de API cadastrado.");
        }
        if (alvo.formato() == null || alvo.formato().isBlank()) {
            throw new RegraDeNegocioException(
                    "O conjunto " + conjuntoId + " nao tem o formato da API cadastrado.");
        }
        return FormatoApi.valueOf(alvo.formato());
    }

    private static void recusarRespostaRuim(int status, String tipo, long bytes) {
        if (status >= 300 && status < 400) {
            throw new RegraDeNegocioException(
                    "O endereco respondeu " + status + " e manda seguir para outro lugar. "
                    + "Cadastre o endereco final, nao o que redireciona.");
        }
        if (status >= 400) {
            throw new RegraDeNegocioException(
                    "O endereco respondeu " + status + ". Confira o caminho e se a fonte "
                    + "exige autenticacao.");
        }
        if (bytes == 0) {
            throw new RegraDeNegocioException(
                    "O endereco respondeu " + status + ", mas nao devolveu conteudo nenhum.");
        }
        // Pagina HTML com 200 e quase sempre tela de login ou de erro
        // servida no lugar do dado. Sem esta trava, a tela de login da
        // fonte entraria na zona bruta como se fosse dado.
        if (tipo != null && tipo.toLowerCase(Locale.ROOT).contains("html")) {
            throw new RegraDeNegocioException(
                    "O endereco devolveu uma pagina HTML em vez de dado. "
                    + "Costuma ser pagina de erro ou de login da propria fonte.");
        }
    }

    // O nome importa porque o recebimento decide o formato por ele. Se a
    // URL nao termina com a extensao do formato declarado, ela e posta --
    // senao um endereco como /ows?service=WFS entraria sem extensao e
    // seria recusado por formato.
    private static String nomear(Alvo alvo, String competencia, FormatoApi formato) {
        String base = segmento(alvo.fonte()) + "_" + segmento(alvo.nome());
        if (base.length() > LIMITE_NOME) base = base.substring(0, LIMITE_NOME);
        String instante = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssSSS'Z'")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        String extensao = switch (formato) {
            case GEOJSON -> "geojson";
            case JSON -> "json";
            case CSV -> "csv";
            case WFS -> "xml";
        };
        return base + "_" + competencia + "_" + instante + "." + extensao;
    }

    private static String segmento(String valor) {
        String texto = Normalizer.normalize(valor == null ? "" : valor, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        return texto.isEmpty() ? "SEM_NOME" : texto;
    }

    private static void apagar(Path temporario) {
        if (temporario == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporario);
        } catch (IOException naoApagou) {
            log.warn("Temporario da coleta nao foi apagado: {}", temporario);
        }
    }
}