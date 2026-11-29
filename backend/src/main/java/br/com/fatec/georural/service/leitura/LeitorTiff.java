package br.com.fatec.georural.service.leitura;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

// Le os METADADOS de um GeoTIFF: ordem de bytes, dimensoes, escala do
// pixel, ponto de amarracao e o codigo EPSG das GeoKeys.
//
// Nao le pixel, e isso nao e preguica: o raster do PRODES cobre
// 8.514.391 km2 a cerca de 10 m, o que da centenas de bilhoes de
// pixels. Varrer isso dentro de uma requisicao nao acontece com
// biblioteca nenhuma. A contagem de classes e da etapa CALCULO, onde o
// recorte por imovel reduz o volume.
public final class LeitorTiff {

    private static final int LARGURA = 256;
    private static final int ALTURA = 257;
    private static final int BITS_POR_AMOSTRA = 258;
    private static final int ESCALA_DO_PIXEL = 33550;
    private static final int PONTO_DE_AMARRACAO = 33922;
    private static final int GEO_KEYS = 34735;

    private static final int CHAVE_DO_SISTEMA_PROJETADO = 3072;
    private static final int CHAVE_DO_SISTEMA_GEOGRAFICO = 2048;

    private LeitorTiff() {
    }

    public record Metadados(String ordemDeBytes, long largura, long altura,
                            Integer bitsPorAmostra, Integer epsg,
                            Double resolucaoX, Double resolucaoY,
                            boolean georreferenciado) {
    }

    public static Metadados ler(Path arquivo) throws IOException {
        byte[] bruto = Files.readAllBytes(arquivo);
        if (bruto.length < 8) {
            throw new IOException("O arquivo e menor que o cabecalho de um TIFF.");
        }

        ByteOrder ordem;
        String nomeDaOrdem;
        if (bruto[0] == 'I' && bruto[1] == 'I') {
            ordem = ByteOrder.LITTLE_ENDIAN;
            nomeDaOrdem = "II (little-endian)";
        } else if (bruto[0] == 'M' && bruto[1] == 'M') {
            ordem = ByteOrder.BIG_ENDIAN;
            nomeDaOrdem = "MM (big-endian)";
        } else {
            throw new IOException("O arquivo nao comeca com a marca de ordem de bytes de um TIFF.");
        }

        var buffer = ByteBuffer.wrap(bruto).order(ordem);
        int versao = Short.toUnsignedInt(buffer.getShort(2));
        if (versao != 42) {
            throw new IOException("O TIFF declara versao " + versao
                    + ", e o formato classico usa 42. BigTIFF nao e lido por esta versao.");
        }

        int inicioDoDiretorio = buffer.getInt(4);
        Map<Integer, long[]> tags = tags(buffer, inicioDoDiretorio, bruto.length);

        Long largura = primeiro(tags.get(LARGURA));
        Long altura = primeiro(tags.get(ALTURA));
        Long bits = primeiro(tags.get(BITS_POR_AMOSTRA));

        long[] escala = tags.get(ESCALA_DO_PIXEL);
        Double resX = escala != null && escala.length > 0 ? Double.longBitsToDouble(escala[0]) : null;
        Double resY = escala != null && escala.length > 1 ? Double.longBitsToDouble(escala[1]) : null;

        boolean georreferenciado = tags.containsKey(ESCALA_DO_PIXEL)
                && tags.containsKey(PONTO_DE_AMARRACAO);

        return new Metadados(nomeDaOrdem,
                largura == null ? 0 : largura,
                altura == null ? 0 : altura,
                bits == null ? null : bits.intValue(),
                epsg(tags.get(GEO_KEYS)),
                resX, resY, georreferenciado);
    }

    private static Map<Integer, long[]> tags(ByteBuffer buffer, int inicio, int limite) {
        var tags = new LinkedHashMap<Integer, long[]>();
        if (inicio <= 0 || inicio + 2 > limite) {
            return tags;
        }

        int quantas = Short.toUnsignedInt(buffer.getShort(inicio));
        for (int i = 0; i < quantas; i++) {
            int pos = inicio + 2 + i * 12;
            if (pos + 12 > limite) {
                break;
            }

            int codigo = Short.toUnsignedInt(buffer.getShort(pos));
            int tipo = Short.toUnsignedInt(buffer.getShort(pos + 2));
            long quantidade = Integer.toUnsignedLong(buffer.getInt(pos + 4));
            int valorOuOffset = buffer.getInt(pos + 8);

            tags.put(codigo, valores(buffer, tipo, quantidade, pos + 8, limite));
        }
        return tags;
    }

    // Guarda SHORT, LONG e DOUBLE. O double vai como bits crus porque o
    // mapa e de long -- quem le converte de volta.
    //
    // O pulo do gato do TIFF: quando os valores cabem em quatro bytes,
    // eles ficam NO PROPRIO campo; so acima disso o campo passa a ser um
    // offset para outro lugar do arquivo. Tratar sempre como offset le
    // lixo nas tags pequenas, que sao justamente largura e altura.
    private static long[] valores(ByteBuffer buffer, int tipo, long quantidade,
                                  int posicaoDoCampo, int limite) {

        int passo = switch (tipo) {
            case 1, 2, 6, 7 -> 1;
            case 3, 8 -> 2;
            case 4, 9, 11 -> 4;
            case 5, 10, 12 -> 8;
            default -> 2;
        };

        long bytesNecessarios = quantidade * passo;
        int base = bytesNecessarios <= 4
                ? posicaoDoCampo
                : buffer.getInt(posicaoDoCampo);

        int quantas = (int) Math.min(quantidade, 64);
        long[] saida = new long[quantas];

        for (int i = 0; i < quantas; i++) {
            int onde = base + i * passo;
            if (onde < 0 || onde + passo > limite) {
                return Arrays.copyOf(saida, i);
            }
            saida[i] = switch (passo) {
                case 8 -> buffer.getLong(onde);
                case 4 -> Integer.toUnsignedLong(buffer.getInt(onde));
                case 2 -> Short.toUnsignedInt(buffer.getShort(onde));
                default -> buffer.get(onde) & 0xFF;
            };
        }
        return saida;
    }

    private static Integer epsg(long[] geoKeys) {
        if (geoKeys == null || geoKeys.length < 8) {
            return null;
        }
        for (int i = 4; i + 3 < geoKeys.length; i += 4) {
            int chave = (int) geoKeys[i];
            if (chave == CHAVE_DO_SISTEMA_PROJETADO || chave == CHAVE_DO_SISTEMA_GEOGRAFICO) {
                int valor = (int) geoKeys[i + 3];
                if (valor > 1000 && valor < 40000) {
                    return valor;
                }
            }
        }
        return null;
    }

    private static Long primeiro(long[] valores) {
        return valores == null || valores.length == 0 ? null : valores[0];
    }
}
