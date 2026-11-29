package br.com.fatec.georural.service.leitura;

import java.util.Locale;

// Descobre o codigo EPSG a partir do texto do .prj.
//
// O .prj e WKT, e as fontes brasileiras escrevem o mesmo sistema de
// formas diferentes: o CAR grava GEOGCS["SIRGAS 2000", ...] com espaco,
// o IBGE e o IBAMA gravam GCS_SIRGAS_2000 com sublinhado. Nenhum dos
// dois declara o EPSG explicitamente -- entao reconhecer pelo nome do
// datum e o unico caminho sem trazer uma biblioteca de projecoes.
public final class LeitorPrj {

    public static final int SIRGAS_2000 = 4674;
    public static final int SAD_69 = 4618;
    public static final int WGS_84 = 4326;

    private LeitorPrj() {
    }

    public static Integer epsg(String wkt) {
        if (wkt == null || wkt.isBlank()) {
            return null;
        }

        // Quando a fonte declara AUTHORITY no fim, ela manda.
        Integer declarado = autoridade(wkt);
        if (declarado != null) {
            return declarado;
        }

        String texto = wkt.toUpperCase(Locale.ROOT).replace('_', ' ');

        if (texto.contains("SIRGAS 2000") || texto.contains("SIRGAS2000")) {
            return SIRGAS_2000;
        }
        if (texto.contains("SOUTH AMERICAN DATUM 1969") || texto.contains("SAD69")
                || texto.contains("SAD 69")) {
            return SAD_69;
        }
        if (texto.contains("WGS 84") || texto.contains("WGS1984") || texto.contains("WGS 1984")) {
            return WGS_84;
        }
        return null;
    }

    // Procura o ultimo AUTHORITY["EPSG","nnnn"] do WKT: o de fora e o do
    // sistema, e os de dentro sao do esferoide e do primeiro meridiano.
    private static Integer autoridade(String wkt) {
        String alvo = "AUTHORITY[\"EPSG\",\"";
        int ultimo = wkt.toUpperCase(Locale.ROOT).lastIndexOf(alvo);
        if (ultimo < 0) {
            return null;
        }
        int inicio = ultimo + alvo.length();
        int fim = wkt.indexOf('"', inicio);
        if (fim < 0) {
            return null;
        }
        try {
            return Integer.valueOf(wkt.substring(inicio, fim).trim());
        } catch (NumberFormatException naoEraNumero) {
            return null;
        }
    }
}
