package br.com.fatec.georural.dto.esquema;

import java.text.Normalizer;
import java.util.Locale;

// Comparacao de nome e de valor contra o esquema: sem acento, sem caixa,
// sem espaco em volta. As fontes divergem na grafia do mesmo valor --
// "PARANA", "Parana", "PARANA" com acento -- e reprovar por acento seria
// reprovar dado correto. O "_" sobrevive de proposito: e ele que separa
// shp_cnuc_2024_10_pol de shp_cnuc_2024_10_pt.
public final class Nomes {

    private Nomes() {
    }

    public static String normalizar(String valor) {
        if (valor == null) {
            return "";
        }
        String semAcento = Normalizer.normalize(valor.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return semAcento.toUpperCase(Locale.ROOT);
    }

    public static boolean mesmoValor(String umLado, String outroLado) {
        return normalizar(umLado).equals(normalizar(outroLado));
    }
}