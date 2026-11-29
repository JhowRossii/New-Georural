package br.com.fatec.georural.service.leitura;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Le CSV sem biblioteca, com os tres defeitos que as fontes reais tem.
//
// O CSV de focos do INPE entrega " -25.891960 " com espaco em volta de
// todo valor, e o CSV do CNUC comeca com BOM e usa ponto e virgula. Os
// dois sao oficiais e os dois quebram um split ingenuo.
public final class LeitorCsv {

    // O BOM vai como numero e nao como caractere: literal invisivel no
    // meio do codigo e divida escondida -- ninguem ve que esta la.
    private static final char BOM = (char) 0xFEFF;

    private LeitorCsv() {
    }

    public record Tabela(List<String> colunas, List<Map<String, String>> registros,
                         char separador, long totalDeLinhas, boolean completa) {
    }

    public static Tabela ler(InputStream conteudo, Charset codificacao,
                             String separadorDeclarado, int tetoDeRegistros) throws IOException {

        var leitor = new BufferedReader(new InputStreamReader(conteudo, codificacao));

        String cabecalho = leitor.readLine();
        if (cabecalho == null) {
            throw new IOException("O arquivo CSV esta vazio.");
        }
        if (!cabecalho.isEmpty() && cabecalho.charAt(0) == BOM) {
            cabecalho = cabecalho.substring(1);
        }

        char separador = separadorDeclarado != null && !separadorDeclarado.isEmpty()
                ? separadorDeclarado.charAt(0)
                : descobrirSeparador(cabecalho);

        List<String> colunas = partir(cabecalho, separador);
        var registros = new ArrayList<Map<String, String>>();
        long linhas = 0;
        boolean completa = true;

        String linha;
        while ((linha = leitor.readLine()) != null) {
            if (linha.isBlank()) {
                continue;
            }
            linhas++;
            if (registros.size() >= tetoDeRegistros) {
                completa = false;
                continue;
            }

            List<String> valores = partir(linha, separador);
            var registro = new LinkedHashMap<String, String>();
            for (int i = 0; i < colunas.size(); i++) {
                registro.put(colunas.get(i), i < valores.size() ? valores.get(i) : "");
            }
            registros.add(registro);
        }

        return new Tabela(colunas, registros, separador, linhas, completa);
    }

    private static char descobrirSeparador(String cabecalho) {
        int virgulas = contar(cabecalho, ',');
        int pontoEVirgulas = contar(cabecalho, ';');
        int tabulacoes = contar(cabecalho, '\t');

        if (pontoEVirgulas >= virgulas && pontoEVirgulas >= tabulacoes) {
            return ';';
        }
        return tabulacoes > virgulas ? '\t' : ',';
    }

    private static int contar(String texto, char alvo) {
        return (int) texto.chars().filter(c -> c == alvo).count();
    }

    // Respeita aspas: valor entre aspas pode conter o separador, e aspas
    // dobradas dentro dele representam uma aspa literal.
    private static List<String> partir(String linha, char separador) {
        var campos = new ArrayList<String>();
        var atual = new StringBuilder();
        boolean dentroDeAspas = false;

        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);

            if (c == '"') {
                if (dentroDeAspas && i + 1 < linha.length() && linha.charAt(i + 1) == '"') {
                    atual.append('"');
                    i++;
                } else {
                    dentroDeAspas = !dentroDeAspas;
                }
            } else if (c == separador && !dentroDeAspas) {
                campos.add(atual.toString().trim());
                atual.setLength(0);
            } else {
                atual.append(c);
            }
        }
        campos.add(atual.toString().trim());
        return campos;
    }
}
