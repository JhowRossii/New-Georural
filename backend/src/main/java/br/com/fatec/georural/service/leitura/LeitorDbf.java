package br.com.fatec.georural.service.leitura;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Le a tabela de atributos de um shapefile. O DBF e um formato de 1983,
// publicado e simples: 32 bytes de cabecalho, 32 bytes por campo, e
// registros de tamanho fixo.
//
// E por isso que a US#08 nao precisa de biblioteca: campos, tipos,
// dominios e areas -- quase tudo que ela valida -- vem daqui.
public final class LeitorDbf {

    private static final int TAMANHO_DO_CABECALHO = 32;
    private static final int TAMANHO_DO_DESCRITOR = 32;
    private static final byte FIM_DOS_DESCRITORES = 0x0D;
    private static final byte REGISTRO_APAGADO = '*';

    private LeitorDbf() {
    }

    public record Campo(String nome, char tipo, int tamanho, int decimais) {

        // Traduz o codigo de uma letra do DBF para o nome que o
        // tip_esquema usa.
        public String tipoLegivel() {
            return switch (tipo) {
                case 'C' -> "TEXTO";
                case 'N', 'F' -> "NUMERO";
                case 'D' -> "DATA";
                case 'L' -> "LOGICO";
                default -> "OUTRO";
            };
        }
    }

    public record Tabela(List<Campo> campos, List<Map<String, String>> registros,
                        long totalDeRegistros, boolean completa) {
    }

    public static Tabela ler(InputStream conteudo, Charset codificacao, int tetoDeRegistros)
            throws IOException {

        byte[] cabecalho = conteudo.readNBytes(TAMANHO_DO_CABECALHO);
        if (cabecalho.length < TAMANHO_DO_CABECALHO) {
            throw new IOException("O arquivo e menor que o cabecalho de um DBF.");
        }

        var cab = ByteBuffer.wrap(cabecalho).order(ByteOrder.LITTLE_ENDIAN);
        long total = Integer.toUnsignedLong(cab.getInt(4));
        int tamanhoDoCabecalho = Short.toUnsignedInt(cab.getShort(8));
        int tamanhoDoRegistro = Short.toUnsignedInt(cab.getShort(10));

        if (tamanhoDoRegistro <= 1 || tamanhoDoCabecalho <= TAMANHO_DO_CABECALHO) {
            throw new IOException("O cabecalho do DBF declara tamanhos impossiveis.");
        }

        byte[] descritores = conteudo.readNBytes(tamanhoDoCabecalho - TAMANHO_DO_CABECALHO);
        if (descritores.length != tamanhoDoCabecalho - TAMANHO_DO_CABECALHO
                || descritores[descritores.length - 1] != FIM_DOS_DESCRITORES) {
            throw new IOException("Descritores DBF truncados ou invalidos.");
        }
        List<Campo> campos = campos(descritores, codificacao);
        if (1 + campos.stream().mapToInt(Campo::tamanho).sum() != tamanhoDoRegistro) {
            throw new IOException("Tamanho dos campos DBF diverge do tamanho do registro.");
        }
        if (campos.isEmpty()) {
            throw new IOException("O DBF nao declara nenhum campo.");
        }

        var registros = new ArrayList<Map<String, String>>();
        boolean completa = true;
        long lidos = 0;

        while (lidos < total) {
            byte[] linha = conteudo.readNBytes(tamanhoDoRegistro);
            if (linha.length < tamanhoDoRegistro) {
                throw new IOException("Registro DBF truncado.");
            }
            lidos++;

            // O DBF nao remove registro: marca com asterisco no primeiro
            // byte. Validar linha apagada seria reprovar dado que a fonte
            // ja considerou morto.
            if (linha[0] == REGISTRO_APAGADO) {
                continue;
            }

            if (registros.size() >= tetoDeRegistros) {
                completa = false;
                break;
            }
            registros.add(linha(linha, campos, codificacao));
        }

        return new Tabela(campos, registros, total, completa);
    }

    private static List<Campo> campos(byte[] descritores, Charset codificacao) {
        var campos = new ArrayList<Campo>();

        for (int pos = 0; pos + TAMANHO_DO_DESCRITOR <= descritores.length;
             pos += TAMANHO_DO_DESCRITOR) {

            if (descritores[pos] == FIM_DOS_DESCRITORES) {
                break;
            }

            int fimDoNome = 0;
            while (fimDoNome < 11 && descritores[pos + fimDoNome] != 0) {
                fimDoNome++;
            }

            String nome = new String(descritores, pos, fimDoNome, codificacao).trim();
            char tipo = (char) (descritores[pos + 11] & 0xFF);
            int tamanho = descritores[pos + 16] & 0xFF;
            int decimais = descritores[pos + 17] & 0xFF;

            if (!nome.isEmpty() && tamanho > 0) {
                campos.add(new Campo(nome, tipo, tamanho, decimais));
            }
        }
        return campos;
    }

    private static Map<String, String> linha(byte[] bruto, List<Campo> campos, Charset codificacao) {
        var valores = new LinkedHashMap<String, String>();
        int off = 1;

        for (Campo campo : campos) {
            if (off + campo.tamanho() > bruto.length) {
                break;
            }
            valores.put(campo.nome(),
                    new String(bruto, off, campo.tamanho(), codificacao).trim());
            off += campo.tamanho();
        }
        return valores;
    }
}
