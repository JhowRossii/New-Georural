package br.com.fatec.georural.service.leitura;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// Abre o arquivo recebido e entrega uma Amostra por camada encontrada,
// qualquer que seja o formato.
//
// Extrai para um diretorio temporario em vez de ler em streaming, e isso
// e deliberado: um shapefile sao CINCO arquivos irmaos (.shp, .dbf,
// .prj, .cpg, .shx) que precisam estar juntos para fazer sentido, e o
// pacote do SICAR e zip com zip dentro. Em streaming daria para ler um
// de cada vez, nunca o conjunto.
@Component
public class ColetorDeAmostras {

    private static final Logger log = LoggerFactory.getLogger(ColetorDeAmostras.class);

    private static final int NIVEL_MAXIMO = 3;
    private static final long TETO_DE_BYTES_EXTRAIDOS = 4L * 1024 * 1024 * 1024;
    private static final int TETO_DE_ARQUIVOS = 20_000;

    private final LeitorGeoJson geoJson;

    public ColetorDeAmostras(LeitorGeoJson geoJson) {
        this.geoJson = geoJson;
    }

    public record Coleta(List<Amostra> amostras, String ressalva) {
    }

    public Coleta coletar(InputStream conteudo, String nomeOriginal, int tetoDeRegistros) {
        Path pasta = null;
        try {
            pasta = Files.createTempDirectory("georural-validar-");
            var contador = new Contador();

            if (ehCompactado(nomeOriginal)) {
                extrair(conteudo, pasta, 1, contador);
            } else {
                Files.copy(conteudo, pasta.resolve(seguro(nomeOriginal)),
                        StandardCopyOption.REPLACE_EXISTING);
            }

            List<Amostra> amostras = varrer(pasta, tetoDeRegistros);
            return new Coleta(amostras, contador.ressalva);

        } catch (Exception falha) {
            log.error("Falha ao abrir {} para validacao: {}", nomeOriginal, falha.toString(), falha);
            return new Coleta(List.of(),
                    "Nao foi possivel abrir o arquivo para validar: " + falha.getMessage());
        } finally {
            apagar(pasta);
        }
    }

    private void extrair(InputStream conteudo, Path pasta, int nivel, Contador contador)
            throws IOException {

        var zip = new ZipInputStream(conteudo);
        ZipEntry entrada;

        while ((entrada = zip.getNextEntry()) != null) {
            if (entrada.isDirectory() || contador.estourou()) {
                continue;
            }

            String nome = seguro(entrada.getName());
            if (nome.isEmpty()) {
                continue;
            }

            Path destino = pasta.resolve(nome);
            long copiados = Files.copy(zip, destino, StandardCopyOption.REPLACE_EXISTING);
            contador.somar(copiados);

            // Zip dentro de zip: o pacote do SICAR e exatamente isso. A
            // pasta de dentro recebe o nome do zip, para a camada nao
            // perder de onde veio.
            if (ehCompactado(nome) && nivel < NIVEL_MAXIMO) {
                Path subpasta = pasta.resolve(nome + ".conteudo");
                Files.createDirectories(subpasta);
                try (InputStream dentro = Files.newInputStream(destino)) {
                    extrair(dentro, subpasta, nivel + 1, contador);
                } catch (IOException naoEraZip) {
                    log.debug("{} tem extensao de pacote e nao abriu: {}", nome, naoEraZip.toString());
                }
                Files.deleteIfExists(destino);
            }
        }
    }

    private List<Amostra> varrer(Path pasta, int tetoDeRegistros) throws IOException {
        var amostras = new ArrayList<Amostra>();

        try (var caminhos = Files.walk(pasta)) {
            List<Path> arquivos = caminhos.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();

            for (Path arquivo : arquivos) {
                String nome = arquivo.getFileName().toString();
                String extensao = extensao(nome);

                switch (extensao) {
                    case "SHP" -> amostras.add(doShapefile(arquivo, tetoDeRegistros));
                    case "CSV", "TXT" -> amostras.add(doCsv(arquivo, tetoDeRegistros));
                    case "GEOJSON", "JSON" -> amostras.add(doGeoJson(arquivo, tetoDeRegistros));
                    case "TIF", "TIFF" -> amostras.add(doTiff(arquivo));
                    default -> { }
                }
            }
        }
        return amostras;
    }

    private Amostra doShapefile(Path shp, int tetoDeRegistros) {
        String camada = semExtensao(shp.getFileName().toString());

        try {
            LeitorShp.Cabecalho cabecalho;
            try (InputStream entrada = Files.newInputStream(shp)) {
                cabecalho = LeitorShp.ler(entrada);
            }

            long quantidade = conferirEstruturaShp(shp, cabecalho.tipo());
            Path dbf = irmao(shp, "dbf");
            Path prj = irmao(shp, "prj");
            Charset codificacao = Codificacoes.doDbf(irmao(shp, "cpg"));

            Integer srs = prj != null ? LeitorPrj.epsg(Files.readString(prj, StandardCharsets.ISO_8859_1)) : null;

            if (dbf == null) {
                return new Amostra(camada, "SHP", srs, cabecalho.geometria(), List.of(), Map.of(),
                        List.of(), 0, false,
                        "A camada nao tem o .dbf ao lado do .shp, entao nao ha atributo para validar.");
            }

            LeitorDbf.Tabela tabela;
            try (InputStream entrada = Files.newInputStream(dbf)) {
                tabela = LeitorDbf.ler(entrada, codificacao, tetoDeRegistros);
            }

            if (quantidade != tabela.totalDeRegistros()) {
                throw new IOException("Quantidade de registros SHP e DBF divergente.");
            }
            if (quantidade == 0) {
                throw new IOException("Shapefile sem registros.");
            }
            var nomes = tabela.campos().stream().map(LeitorDbf.Campo::nome).toList();
            var tipos = tabela.campos().stream().collect(java.util.stream.Collectors.toMap(
                    LeitorDbf.Campo::nome, LeitorDbf.Campo::tipoLegivel, (a, b) -> a,
                    java.util.LinkedHashMap::new));

            return new Amostra(camada, "SHP", srs, cabecalho.geometria(), nomes, tipos,
                    tabela.registros(), tabela.totalDeRegistros(), tabela.completa(),
                    tabela.completa() ? null
                            : "A leitura parou em " + tabela.registros().size()
                              + " dos " + tabela.totalDeRegistros() + " registros.");

        } catch (Exception falha) {
            return Amostra.falha(camada, "SHP", "Nao deu para ler esta camada: " + falha.getMessage());
        }
    }

    private static long conferirEstruturaShp(Path shp, int tipo) throws IOException {
        long tamanho = Files.size(shp);
        try (var entrada = new java.io.DataInputStream(Files.newInputStream(shp))) {
            entrada.skipNBytes(24);
            long declarado = 2L * entrada.readInt();
            if (declarado != tamanho) {
                throw new IOException("Tamanho declarado no SHP difere do tamanho real.");
            }
            entrada.skipNBytes(72);
            long restante = tamanho - 100;
            long registros = 0;
            while (restante > 0) {
                if (restante < 12) throw new IOException("Registro SHP truncado.");
                int numero = entrada.readInt();
                long bytes = 2L * entrada.readInt();
                if (numero != registros + 1 || bytes < 4 || bytes > restante - 8) {
                    throw new IOException("Cabecalho de registro SHP invalido.");
                }
                int tipoRegistro = Integer.reverseBytes(entrada.readInt());
                if (tipoRegistro != tipo) {
                    throw new IOException("Geometria nula ou tipo divergente no registro SHP " + numero);
                }
                entrada.skipNBytes(bytes - 4);
                restante -= bytes + 8;
                registros++;
            }
            return registros;
        }
    }

    private Amostra doCsv(Path arquivo, int tetoDeRegistros) {
        String camada = semExtensao(arquivo.getFileName().toString());
        try (InputStream entrada = Files.newInputStream(arquivo)) {
            var tabela = LeitorCsv.ler(entrada, StandardCharsets.UTF_8, null, tetoDeRegistros);
            return new Amostra(camada, "CSV", null, null, tabela.colunas(), Map.of(),
                    tabela.registros(), tabela.totalDeLinhas(), tabela.completa(),
                    tabela.completa() ? null
                            : "A leitura parou em " + tabela.registros().size()
                              + " das " + tabela.totalDeLinhas() + " linhas.");
        } catch (Exception falha) {
            return Amostra.falha(camada, "CSV", "Nao deu para ler o CSV: " + falha.getMessage());
        }
    }

    private Amostra doGeoJson(Path arquivo, int tetoDeRegistros) {
        String camada = semExtensao(arquivo.getFileName().toString());
        try {
            var colecao = geoJson.ler(arquivo, tetoDeRegistros);
            return new Amostra(camada, "GEOJSON", colecao.epsg(), colecao.geometria(),
                    colecao.propriedades(), Map.of(), colecao.registros(),
                    colecao.total(), colecao.completa(),
                    colecao.completa() ? null : "A leitura parou antes do fim da colecao.",
                    colecao.numerosNativosPorLinha());
        } catch (Exception falha) {
            return Amostra.falha(camada, "GEOJSON", "Nao deu para ler o GeoJSON: " + falha.getMessage());
        }
    }

    private Amostra doTiff(Path arquivo) {
        String camada = semExtensao(arquivo.getFileName().toString());
        try {
            var meta = LeitorTiff.ler(arquivo);
            var descricao = new java.util.LinkedHashMap<String, String>();
            descricao.put("ordemDeBytes", meta.ordemDeBytes());
            descricao.put("largura", String.valueOf(meta.largura()));
            descricao.put("altura", String.valueOf(meta.altura()));
            descricao.put("bitsPorAmostra", String.valueOf(meta.bitsPorAmostra()));
            descricao.put("resolucaoX", String.valueOf(meta.resolucaoX()));
            descricao.put("resolucaoY", String.valueOf(meta.resolucaoY()));
            descricao.put("georreferenciado", String.valueOf(meta.georreferenciado()));

            // O raster vai como UMA linha de metadados, nao como pixels.
            // Contar classe de pixel e da etapa CALCULO: o PRODES Brasil
            // tem centenas de bilhoes deles.
            return new Amostra(camada, "TIF", meta.epsg(), "RASTER",
                    List.copyOf(descricao.keySet()), Map.of(), List.of(descricao), 1, true,
                    meta.georreferenciado() ? null
                            : "O TIFF nao tem as tags de georreferencia, entao nao da para situar os pixels no mapa.");
        } catch (Exception falha) {
            return Amostra.falha(camada, "TIF", "Nao deu para ler o TIFF: " + falha.getMessage());
        }
    }

    private static Path irmao(Path shp, String extensao) {
        String base = semExtensao(shp.getFileName().toString());
        for (String variante : List.of(extensao, extensao.toUpperCase(Locale.ROOT))) {
            Path alvo = shp.resolveSibling(base + "." + variante);
            if (Files.isRegularFile(alvo)) {
                return alvo;
            }
        }
        return null;
    }

    private static boolean ehCompactado(String nome) {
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

    // Achata o caminho interno e tira ".." e barras: entrada de zip com
    // caminho relativo e o ataque de travessia de diretorio classico, e
    // aqui a gente escreve em disco de verdade.
    private static String seguro(String nome) {
        if (nome == null) {
            return "";
        }
        String achatado = nome.replace('\\', '/');
        int barra = achatado.lastIndexOf('/');
        String folha = barra < 0 ? achatado : achatado.substring(barra + 1);
        return folha.replace("..", "_").trim();
    }

    private static void apagar(Path pasta) {
        if (pasta == null) {
            return;
        }
        try (var caminhos = Files.walk(pasta)) {
            caminhos.sorted(Comparator.reverseOrder()).forEach(caminho -> {
                try {
                    Files.deleteIfExists(caminho);
                } catch (IOException falha) {
                    log.warn("Nao deu para apagar {}: {}", caminho, falha.toString());
                }
            });
        } catch (IOException falha) {
            log.warn("Nao deu para limpar a pasta temporaria {}: {}", pasta, falha.toString());
        }
    }

    private static final class Contador {
        private long bytes;
        private int arquivos;
        private String ressalva;

        void somar(long quantos) {
            bytes += quantos;
            arquivos++;
        }

        boolean estourou() {
            if (bytes > TETO_DE_BYTES_EXTRAIDOS) {
                if (ressalva == null) {
                    ressalva = "O pacote passou de " + (TETO_DE_BYTES_EXTRAIDOS / 1024 / 1024 / 1024)
                            + " GB descomprimidos e a extracao parou ai.";
                }
                return true;
            }
            if (arquivos >= TETO_DE_ARQUIVOS) {
                if (ressalva == null) {
                    ressalva = "O pacote passou de " + TETO_DE_ARQUIVOS
                            + " arquivos e a extracao parou ai.";
                }
                return true;
            }
            return false;
        }
    }
}
