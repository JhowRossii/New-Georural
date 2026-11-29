package br.com.fatec.georural.service.leitura;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

// Le as geometrias do .shp e devolve WKT. Sem dependencia nova: o
// formato e publicado pela ESRI e o cabecalho ja era lido pelo
// LeitorShp da US#08 -- aqui descemos para os vertices.
//
// Duas coisas que o formato esconde e que custariam caro:
//
// 1. ORIENTACAO. No shapefile o anel externo e HORARIO e o buraco e
//    anti-horario. No WKT e no Oracle e o contrario. Entregar sem
//    inverter da ORA-13367 na validacao -- foi o erro que o teste de
//    orientacao no banco mostrou. Por isso todo anel sai invertido.
//
// 2. MULTIPOLIGONO. O shapefile nao separa poligono de buraco: joga
//    todos os aneis numa lista so. Quem decide e o sinal da area: cada
//    anel horario abre um poligono novo, cada anti-horario e buraco do
//    poligono aberto por ultimo.
public final class LeitorGeometriaShp {

    private LeitorGeometriaShp() {
    }

    public record Feicao(int numero, String wkt, int vertices) {
    }

    private static final int MAGIA = 9994;

    public static List<Feicao> ler(byte[] shp, int teto) {
        if (shp == null || shp.length < 100) {
            throw new IllegalArgumentException("O .shp tem menos que o cabecalho de 100 bytes.");
        }
        ByteBuffer grande = ByteBuffer.wrap(shp).order(ByteOrder.BIG_ENDIAN);
        if (grande.getInt(0) != MAGIA) {
            throw new IllegalArgumentException("O arquivo nao comeca com a assinatura 9994 de um .shp.");
        }

        var feicoes = new ArrayList<Feicao>();
        ByteBuffer b = ByteBuffer.wrap(shp).order(ByteOrder.LITTLE_ENDIAN);
        int p = 100;

        while (p + 8 <= shp.length && feicoes.size() < teto) {
            int numero = grande.getInt(p);
            int palavras = grande.getInt(p + 4);
            int corpo = p + 8;
            int fim = corpo + palavras * 2;
            if (palavras <= 0 || fim > shp.length) {
                break;
            }
            int tipo = b.getInt(corpo);
            var saida = new StringBuilder();
            int vertices = converter(b, corpo, tipo, saida);
            if (vertices > 0) {
                feicoes.add(new Feicao(numero, saida.toString(), vertices));
            }
            p = fim;
        }
        return feicoes;
    }

    // Tipo 0 e o registro nulo: existe no formato e nao e erro.
    private static int converter(ByteBuffer b, int corpo, int tipo, StringBuilder saida) {
        return switch (tipo) {
            case 0 -> 0;
            case 1, 11, 21 -> ponto(b, corpo + 4, saida);
            case 8, 18, 28 -> multiponto(b, corpo, saida);
            case 3, 13, 23 -> linha(b, corpo, saida);
            case 5, 15, 25 -> poligono(b, corpo, saida);
            default -> throw new IllegalArgumentException(
                    "Tipo de geometria " + tipo + " nao e um dos tipos do shapefile.");
        };
    }

    private static int ponto(ByteBuffer b, int base, StringBuilder saida) {
        saida.append("POINT (");
        numero(saida, b.getDouble(base));
        saida.append(' ');
        numero(saida, b.getDouble(base + 8));
        saida.append(')');
        return 1;
    }

    private static int multiponto(ByteBuffer b, int corpo, StringBuilder saida) {
        int n = b.getInt(corpo + 36);
        int base = corpo + 40;
        saida.append("MULTIPOINT (");
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                saida.append(", ");
            }
            saida.append('(');
            numero(saida, b.getDouble(base + 16 * i));
            saida.append(' ');
            numero(saida, b.getDouble(base + 16 * i + 8));
            saida.append(')');
        }
        saida.append(')');
        return n;
    }

    private static int linha(ByteBuffer b, int corpo, StringBuilder saida) {
        int[][] aneis = aneis(b, corpo);
        int base = baseDosPontos(b, corpo);
        if (aneis.length == 1) {
            saida.append("LINESTRING ");
            sequencia(b, base, aneis[0][0], aneis[0][1], false, saida);
        } else {
            saida.append("MULTILINESTRING (");
            for (int i = 0; i < aneis.length; i++) {
                if (i > 0) {
                    saida.append(", ");
                }
                sequencia(b, base, aneis[i][0], aneis[i][1], false, saida);
            }
            saida.append(')');
        }
        return b.getInt(corpo + 40);
    }

    private static int poligono(ByteBuffer b, int corpo, StringBuilder saida) {
        int[][] aneis = aneis(b, corpo);
        int base = baseDosPontos(b, corpo);

        // Agrupa: anel horario abre poligono, anti-horario e buraco.
        var poligonos = new ArrayList<List<int[]>>();
        for (int[] anel : aneis) {
            boolean externo = areaAssinada(b, base, anel[0], anel[1]) < 0;
            if (externo || poligonos.isEmpty()) {
                var novo = new ArrayList<int[]>();
                novo.add(anel);
                poligonos.add(novo);
            } else {
                poligonos.get(poligonos.size() - 1).add(anel);
            }
        }

        boolean multi = poligonos.size() > 1;
        saida.append(multi ? "MULTIPOLYGON (" : "POLYGON ");
        for (int i = 0; i < poligonos.size(); i++) {
            if (i > 0) {
                saida.append(", ");
            }
            saida.append('(');
            List<int[]> partes = poligonos.get(i);
            for (int j = 0; j < partes.size(); j++) {
                if (j > 0) {
                    saida.append(", ");
                }
                // invertido: o shapefile e o oposto do WKT
                sequencia(b, base, partes.get(j)[0], partes.get(j)[1], true, saida);
            }
            saida.append(')');
        }
        if (multi) {
            saida.append(')');
        }
        return b.getInt(corpo + 40);
    }

    // Os indices de inicio e fim de cada anel, ja resolvidos.
    private static int[][] aneis(ByteBuffer b, int corpo) {
        int npartes = b.getInt(corpo + 36);
        int npontos = b.getInt(corpo + 40);
        if (npartes <= 0 || npontos <= 0) {
            throw new IllegalArgumentException("Geometria sem parte ou sem ponto.");
        }
        int[][] fora = new int[npartes][2];
        for (int i = 0; i < npartes; i++) {
            int inicio = b.getInt(corpo + 44 + 4 * i);
            int fim = (i + 1 < npartes) ? b.getInt(corpo + 44 + 4 * (i + 1)) : npontos;
            fora[i] = new int[] { inicio, fim };
        }
        return fora;
    }

    private static int baseDosPontos(ByteBuffer b, int corpo) {
        return corpo + 44 + 4 * b.getInt(corpo + 36);
    }

    // Formula do cadarco. Negativo = horario = anel externo no shapefile.
    private static double areaAssinada(ByteBuffer b, int base, int inicio, int fim) {
        double soma = 0;
        for (int i = inicio; i < fim - 1; i++) {
            double x1 = b.getDouble(base + 16 * i);
            double y1 = b.getDouble(base + 16 * i + 8);
            double x2 = b.getDouble(base + 16 * (i + 1));
            double y2 = b.getDouble(base + 16 * (i + 1) + 8);
            soma += (x2 - x1) * (y2 + y1);
        }
        return -soma;
    }

    private static void sequencia(ByteBuffer b, int base, int inicio, int fim,
                                  boolean invertido, StringBuilder saida) {
        saida.append('(');
        int n = fim - inicio;
        for (int k = 0; k < n; k++) {
            int i = invertido ? (fim - 1 - k) : (inicio + k);
            if (k > 0) {
                saida.append(", ");
            }
            numero(saida, b.getDouble(base + 16 * i));
            saida.append(' ');
            numero(saida, b.getDouble(base + 16 * i + 8));
        }
        saida.append(')');
    }

    // Oito casas decimais, cerca de um milimetro em grau. String.format
    // aqui custaria caro: o Parana inteiro passa de um milhao de vertices.
    private static void numero(StringBuilder saida, double valor) {
        long x = Math.round(valor * 100_000_000L);
        if (x < 0) {
            saida.append('-');
            x = -x;
        }
        saida.append(x / 100_000_000L).append('.');
        long fracao = x % 100_000_000L;
        for (long divisor = 10_000_000L; divisor > 0; divisor /= 10) {
            saida.append((char) ('0' + (fracao / divisor) % 10));
        }
    }
}