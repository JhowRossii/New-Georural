package br.com.fatec.georural.service.leitura;

import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipInputStream;

// Abre o arquivo da zona bruta e entrega FEICAO por feicao, com a
// geometria ja em WKT. E o irmao do ColetorDeAmostras da US#08: la o
// alvo era a forma da camada, aqui e o conteudo geometrico.
//
// Nao reaproveita o ColetorDeAmostras de proposito. Aquele codigo esta
// provado em dez casos e nao se mexe no que esta provado para
// economizar cem linhas.
@Component
public class ColetorDeFeicoes {

    private static final Logger log = LoggerFactory.getLogger(ColetorDeFeicoes.class);

    private static final int NIVEL_MAXIMO = 3;

    private final ObjectMapper json;

    public ColetorDeFeicoes(ObjectMapper json) {
        this.json = json;
    }

    public record Feicao(String camada, int linha, String identificador, String wkt,
                         Map<String, String> atributos) {
    }

    public record Coleta(List<Feicao> feicoes, List<String> camadas, boolean completa,
                         String ressalva) {
    }

    // O esquema entra porque o CSV nao carrega geometria: quem diz
    // quais colunas sao a coordenada e o tip_esquema, em
    // camposDeCoordenada. Pode vir nulo -- ai o CSV fica de fora com o
    // motivo escrito, nunca em silencio.
    public Coleta coletar(InputStream conteudo, String nomeOriginal, int teto,
                          EsquemaDoTipo esquema) {
        Path pasta = null;
        try {
            pasta = Files.createTempDirectory("georural-feicoes-");
            if (ehZip(nomeOriginal)) {
                abrirZip(conteudo, pasta, 1);
            } else {
                Files.copy(conteudo, pasta.resolve(seguro(nomeOriginal)));
            }
            return varrer(pasta, teto, esquema);
        } catch (RuntimeException erro) {
            throw erro;
        } catch (Exception falha) {
            log.error("Falha ao abrir {} para tratar: {}", nomeOriginal, falha.toString(), falha);
            throw new IllegalStateException("Nao foi possivel abrir o arquivo para tratar: "
                    + falha.getMessage(), falha);
        } finally {
            apagar(pasta);
        }
    }

    private void abrirZip(InputStream conteudo, Path pasta, int nivel) throws Exception {
        try (var zip = new ZipInputStream(conteudo)) {
            var entrada = zip.getNextEntry();
            while (entrada != null) {
                if (!entrada.isDirectory()) {
                    String nome = seguro(entrada.getName());
                    if (!nome.isEmpty()) {
                        Path destino = pasta.resolve(nome);
                        Files.createDirectories(destino.getParent());
                        Files.copy(zip, destino);
                        if (ehZip(nome) && nivel < NIVEL_MAXIMO) {
                            Path dentro = pasta.resolve(nome + ".conteudo");
                            Files.createDirectories(dentro);
                            try (InputStream f = Files.newInputStream(destino)) {
                                abrirZip(f, dentro, nivel + 1);
                            } catch (Exception naoEraZip) {
                                log.debug("{} nao abriu como zip: {}", nome, naoEraZip.toString());
                            }
                        }
                    }
                }
                zip.closeEntry();
                entrada = zip.getNextEntry();
            }
        }
    }

    private Coleta varrer(Path pasta, int teto, EsquemaDoTipo esquema) throws Exception {
        var feicoes = new ArrayList<Feicao>();
        var camadas = new ArrayList<String>();
        boolean completa = true;
        String ressalva = null;

        List<Path> arquivos;
        try (var caminhada = Files.walk(pasta)) {
            arquivos = caminhada.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(Path::toString)).toList();
        }

        for (Path arquivo : arquivos) {
            String nome = arquivo.getFileName().toString();
            String extensao = extensao(nome);
            String camada = semExtensao(nome);
            if (esquema == null || esquema.camada(camada).isEmpty()) {
                continue;
            }
            int resta = teto - feicoes.size();
            if (resta <= 0) {
                completa = false;
                ressalva = "A leitura parou em " + teto + " feicoes.";
                break;
            }

            if ("CSV".equals(extensao)) {
                int antes = feicoes.size();
                String motivo = lerCsv(arquivo, camada, resta, esquema, feicoes);
                if (feicoes.size() > antes) {
                    camadas.add(camada);
                }
                if (motivo != null) {
                    ressalva = ressalva == null ? motivo : ressalva + " " + motivo;
                }
            } else if ("SHP".equals(extensao)) {
                camadas.add(camada);
                lerShapefile(arquivo, camada, resta, feicoes);
            } else if ("GEOJSON".equals(extensao) || "JSON".equals(extensao)) {
                int antes = feicoes.size();
                lerGeoJson(arquivo, camada, resta, feicoes);
                if (feicoes.size() > antes) {
                    camadas.add(camada);
                }
            }
        }
        return new Coleta(feicoes, camadas, completa, ressalva);
    }

    private void lerShapefile(Path shp, String camada, int teto, List<Feicao> saida)
            throws Exception {

        var geometrias = LeitorGeometriaShp.ler(Files.readAllBytes(shp), teto);

        Path dbf = irmao(shp, "dbf");
        List<Map<String, String>> registros = List.of();
        if (dbf != null) {
            Charset codificacao = Codificacoes.doDbf(irmao(shp, "cpg"));
            try (InputStream f = Files.newInputStream(dbf)) {
                var tabela = LeitorDbf.ler(f, codificacao, teto);
                registros = tabela.registros();
                if (!tabela.completa() || registros.size() != tabela.totalDeRegistros())
                    throw new IllegalStateException("DBF incompleto ou com registros excluidos.");
            }
        }

        for (int i = 0; i < geometrias.size(); i++) {
            int linha = geometrias.get(i).numero();
            if (linha < 1 || linha > registros.size()) throw new IllegalStateException("Indice SHP sem DBF correspondente.");
            Map<String, String> atributos = registros.get(linha - 1);
            saida.add(new Feicao(camada, linha, identificador(atributos),
                    geometrias.get(i).wkt(), atributos));
        }
    }

    private void lerGeoJson(Path arquivo, String camada, int teto, List<Feicao> saida)
            throws Exception {

        JsonNode raiz;
        try (InputStream f = Files.newInputStream(arquivo)) {
            raiz = json.readTree(f);
        } catch (Exception naoEraGeoJson) {
            log.debug("{} nao e GeoJSON: {}", arquivo, naoEraGeoJson.toString());
            return;
        }

        JsonNode feicoes = raiz.path("features");
        if (!feicoes.isArray()) {
            return;
        }
        for (int i = 0; i < feicoes.size() && i < teto; i++) {
            JsonNode f = feicoes.get(i);
            String wkt = LeitorGeometriaGeoJson.wkt(f.path("geometry"));
            if (wkt == null) {
                continue;
            }
            var atributos = LeitorGeometriaGeoJson.propriedades(f);
            saida.add(new Feicao(camada, i + 1, identificador(atributos), wkt, atributos));
        }
    }

    // CSV com latitude e longitude em coluna. E o caso do foco de calor
    // do INPE, que passa pela validacao, e aprovado, e antes disto nunca
    // chegava a zona tratada -- o buraco da US#09.
    //
    // Devolve o motivo quando alguma coisa ficou de fora, para a etapa
    // poder dizer na ressalva. Nulo quando entrou tudo.
    private String lerCsv(Path arquivo, String camada, int teto, EsquemaDoTipo esquema,
                          List<Feicao> saida) throws Exception {

        if (esquema == null) {
            return "O CSV \"" + camada + "\" ficou fora da zona tratada: o tipo nao tem "
                    + "esquema, entao nao ha como saber quais colunas carregam a coordenada.";
        }
        var esperada = esquema.camada(camada);
        if (esperada.isEmpty()) {
            return "O CSV \"" + camada + "\" ficou fora: o esquema do tipo nao descreve "
                    + "esta camada.";
        }
        var nomeLon = esperada.get().campoDeLongitude();
        var nomeLat = esperada.get().campoDeLatitude();
        if (nomeLon.isEmpty() || nomeLat.isEmpty()) {
            return "O CSV \"" + camada + "\" ficou fora: o esquema nao declara em "
                    + "camposDeCoordenada quais colunas sao longitude e latitude.";
        }

        LeitorCsv.Tabela tabela;
        try (InputStream f = Files.newInputStream(arquivo)) {
            tabela = LeitorCsv.ler(f, StandardCharsets.UTF_8, esperada.get().separador(), teto);
        }

        int semCoordenada = 0;
        int linha = 0;
        for (Map<String, String> registro : tabela.registros()) {
            linha++;
            if (linha > teto) {
                break;
            }
            Double lon = Numeros.simples(coluna(registro, nomeLon.get())).orElse(null);
            Double lat = Numeros.simples(coluna(registro, nomeLat.get())).orElse(null);
            if (lon == null || lat == null) {
                semCoordenada++;
                continue;
            }
            saida.add(new Feicao(camada, linha, identificador(registro),
                    String.format(Locale.ROOT, "POINT (%.8f %.8f)", lon, lat), registro));
        }

        if (semCoordenada == 0) {
            return null;
        }
        return semCoordenada + " registro(s) do CSV \"" + camada + "\" ficaram de fora por "
                + "nao trazer coordenada legivel.";
    }

    // A fonte diverge na caixa do nome da coluna; o esquema nao pode
    // depender disso.
    private static String coluna(Map<String, String> registro, String nome) {
        String direto = registro.get(nome);
        if (direto != null) {
            return direto;
        }
        for (var par : registro.entrySet()) {
            if (par.getKey().equalsIgnoreCase(nome)) {
                return par.getValue();
            }
        }
        return null;
    }

    // O identificador de negocio de cada fonte, na ordem em que vale.
    // Nenhum e inventado: todos saem dos arquivos reais conferidos.
    private static final List<String> CHAVES = List.of(
            "recibo", "num_tad", "cd_cnuc", "cd_mun", "id_bdq", "foco_id", "cod_imovel");

    private static String identificador(Map<String, String> atributos) {
        for (String chave : CHAVES) {
            for (var par : atributos.entrySet()) {
                if (par.getKey().equalsIgnoreCase(chave)
                        && par.getValue() != null && !par.getValue().isBlank()) {
                    return par.getValue().trim();
                }
            }
        }
        return null;
    }

    private static Path irmao(Path shp, String extensao) {
        String base = shp.toString();
        int ponto = base.lastIndexOf('.');
        if (ponto < 0) {
            return null;
        }
        for (String grafia : new String[] { extensao, extensao.toUpperCase(Locale.ROOT) }) {
            Path tentativa = Path.of(base.substring(0, ponto + 1) + grafia);
            if (Files.isRegularFile(tentativa)) {
                return tentativa;
            }
        }
        return null;
    }

    private static boolean ehZip(String nome) {
        return "ZIP".equals(extensao(nome));
    }

    private static String extensao(String nome) {
        int ponto = nome.lastIndexOf('.');
        return ponto < 0 ? "" : nome.substring(ponto + 1).toUpperCase(Locale.ROOT);
    }

    private static String semExtensao(String nome) {
        int ponto = nome.lastIndexOf('.');
        return ponto < 0 ? nome : nome.substring(0, ponto);
    }

    // O separador do zip tem que ser "/" pela especificacao, mas o
    // Compress-Archive do Windows grava "\". Sem normalizar, o nome da
    // camada sai com a pasta grudada.
    private static String seguro(String nome) {
        if (nome == null) {
            return "";
        }
        var limpo = new ArrayList<String>();
        for (String pedaco : nome.replace('\\', '/').split("/")) {
            if (!pedaco.isBlank() && !"..".equals(pedaco) && !".".equals(pedaco)) {
                limpo.add(pedaco.replaceAll("[:*?\"<>|]", "_"));
            }
        }
        return String.join("/", limpo);
    }

    private static void apagar(Path pasta) {
        if (pasta == null) {
            return;
        }
        try (var caminhada = Files.walk(pasta)) {
            caminhada.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignorado) {
                    log.debug("Nao apagou {}: {}", p, ignorado.toString());
                }
            });
        } catch (Exception ignorado) {
            log.debug("Nao limpou {}: {}", pasta, ignorado.toString());
        }
    }
}