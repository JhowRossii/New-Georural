package br.com.fatec.georural.service.leitura;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

// Le o cabecalho de um shapefile: 100 bytes de tamanho fixo, formato
// publicado pela ESRI.
//
// Isso basta para a US#08 validar tipo de geometria e coordenadas
// plausiveis -- e por isso que a US nao precisa de biblioteca
// geoespacial. Parsear o CORPO do .shp (aneis, autointersecao) e que
// precisaria, e isso ficou como divida.
public final class LeitorShp {

    private static final int MAGICO = 9994;

    private LeitorShp() {
    }

    public record Cabecalho(int tipo, String geometria,
                            double lonMin, double latMin,
                            double lonMax, double latMax) {
    }

    public static Cabecalho ler(InputStream conteudo) throws IOException {
        byte[] bruto = conteudo.readNBytes(100);
        if (bruto.length < 100) {
            throw new IOException("O arquivo tem menos de 100 bytes e nao pode ser um shapefile.");
        }

        int magico = ByteBuffer.wrap(bruto, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt();
        if (magico != MAGICO) {
            throw new IOException("O arquivo nao comeca com a assinatura de shapefile ("
                    + MAGICO + "), e sim com " + magico + ".");
        }

        var corpo = ByteBuffer.wrap(bruto).order(ByteOrder.LITTLE_ENDIAN);
        if (corpo.getInt(28) != 1000) {
            throw new IOException("Versao de shapefile invalida.");
        }
        int tipo = corpo.getInt(32);
        if (tipo == 0 || geometria(tipo).equals("DESCONHECIDO")) {
            throw new IOException("Tipo de geometria invalido no cabecalho: " + tipo);
        }
        double lonMin = corpo.getDouble(36);
        double latMin = corpo.getDouble(44);
        double lonMax = corpo.getDouble(52);
        double latMax = corpo.getDouble(60);

        if (!Double.isFinite(lonMin) || !Double.isFinite(latMin)
                || !Double.isFinite(lonMax) || !Double.isFinite(latMax)
                || lonMin > lonMax || latMin > latMax) {
            throw new IOException("Limites espaciais invalidos.");
        }
        return new Cabecalho(tipo, geometria(tipo), lonMin, latMin, lonMax, latMax);
    }

    // Os codigos sao da especificacao. Os nomes sao os que o tip_esquema
    // usa, para o validador comparar sem traduzir no meio do caminho.
    public static String geometria(int tipo) {
        return switch (tipo) {
            case 0 -> "NULO";
            case 1, 11, 21 -> "PONTO";
            case 3, 13, 23 -> "LINHA";
            case 5, 15, 25 -> "POLIGONO";
            case 8, 18, 28 -> "MULTIPONTO";
            case 31 -> "MULTIPATCH";
            default -> "DESCONHECIDO";
        };
    }
}
