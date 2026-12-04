package br.com.fatec.georural.service.leitura;

import java.util.Optional;

// Converte texto em numero sem adivinhar.
//
// "3.000" no CSV do CNUC sao TRES MIL hectares, e pelas regras
// americanas seriam tres. Erro de fator mil, silencioso, no campo de
// area de uma unidade de conservacao. Entao: quando o esquema declara o
// formato, obedece; quando nao declara e o valor e ambiguo, DIZ que e
// ambiguo em vez de escolher.
public final class Numeros {

    public static final String FORMATO_BRASILEIRO = "NUMERO_BR";

    private Numeros() {
    }

    public record Leitura(Double valor, boolean ambiguo, String observacao) {

        static Leitura certo(double valor) {
            return new Leitura(valor, false, null);
        }

        static Leitura duvida(double valor, String observacao) {
            return new Leitura(valor, true, observacao);
        }

        static Leitura nenhum() {
            return new Leitura(null, false, null);
        }
    }

    public static Leitura ler(String texto, String formatoDeclarado) {
        if (texto == null || texto.isBlank()) {
            return Leitura.nenhum();
        }
        String limpo = texto.trim().replace(" ", "");

        boolean temVirgula = limpo.indexOf(',') >= 0;
        boolean temPonto = limpo.indexOf('.') >= 0;

        if (FORMATO_BRASILEIRO.equals(formatoDeclarado)) {
            return converter(limpo.replace(".", "").replace(',', '.'));
        }

        // Os dois separadores juntos nao tem ambiguidade: o ultimo a
        // aparecer e o decimal, o outro e separador de milhar.
        if (temVirgula && temPonto) {
            return limpo.lastIndexOf(',') > limpo.lastIndexOf('.')
                    ? converter(limpo.replace(".", "").replace(',', '.'))
                    : converter(limpo.replace(",", ""));
        }

        // Virgula sozinha so existe como decimal em portugues.
        if (temVirgula) {
            return converter(limpo.replace(',', '.'));
        }

        // Ponto sozinho e o caso duvidoso: "3.000" pode ser tres mil ou
        // tres. Grupo de exatamente tres digitos depois do unico ponto e
        // a assinatura de separador de milhar, e e quando avisamos.
        if (temPonto && ambiguidadeDeMilhar(limpo)) {
            Leitura comoDecimal = converter(limpo);
            if (comoDecimal.valor() == null) {
                return comoDecimal;
            }
            return Leitura.duvida(comoDecimal.valor(),
                    "O valor \"" + texto.trim() + "\" pode ser " + comoDecimal.valor()
                    + " ou " + limpo.replace(".", "")
                    + ": um ponto seguido de tres digitos e separador de milhar em portugues. "
                    + "Declare o formato do campo no esquema do tipo para resolver.");
        }

        return converter(limpo);
    }

    // DBF N/F e numeros JSON usam ponto decimal, sem agrupamento.
    public static Leitura lerNativo(String texto) {
        if (texto == null || !texto.trim().matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")) {
            return Leitura.nenhum();
        }
        return converter(texto.trim());
    }

    private static boolean ambiguidadeDeMilhar(String limpo) {
        int ponto = limpo.indexOf('.');
        if (ponto < 0 || ponto != limpo.lastIndexOf('.')) {
            return false;
        }
        String depois = limpo.substring(ponto + 1);
        return depois.length() == 3 && depois.chars().allMatch(Character::isDigit);
    }

    private static Leitura converter(String pronto) {
        try {
            double valor = Double.parseDouble(pronto);
            return Double.isFinite(valor) ? Leitura.certo(valor) : Leitura.nenhum();
        } catch (NumberFormatException naoEraNumero) {
            return Leitura.nenhum();
        }
    }

    public static Optional<Double> simples(String texto) {
        return Optional.ofNullable(ler(texto, null).valor());
    }
}
