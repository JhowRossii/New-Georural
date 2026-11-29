package br.com.fatec.georural.service.leitura;

import tools.jackson.databind.JsonNode;

import java.util.Map;

// Converte a geometria de uma feicao GeoJSON em WKT. O GeoJSON ja vem
// na orientacao do WKT, entao aqui nao se inverte anel nenhum -- ao
// contrario do shapefile.
public final class LeitorGeometriaGeoJson {

    private LeitorGeometriaGeoJson() {
    }

    public static String wkt(JsonNode geometria) {
        if (geometria == null || geometria.isNull()) {
            return null;
        }
        JsonNode no = geometria.path("type");
        String tipo = no == null || no.isNull() ? "" : no.asString();
        JsonNode c = geometria.path("coordinates");

        var saida = new StringBuilder();
        switch (tipo) {
            case "Point" -> {
                saida.append("POINT (");
                par(c, saida);
                saida.append(')');
            }
            case "MultiPoint" -> {
                saida.append("MULTIPOINT (");
                lista(c, saida, LeitorGeometriaGeoJson::parEntreParenteses);
                saida.append(')');
            }
            case "LineString" -> {
                saida.append("LINESTRING ");
                sequencia(c, saida);
            }
            case "MultiLineString" -> {
                saida.append("MULTILINESTRING (");
                lista(c, saida, LeitorGeometriaGeoJson::sequencia);
                saida.append(')');
            }
            case "Polygon" -> {
                saida.append("POLYGON ");
                aneis(c, saida);
            }
            case "MultiPolygon" -> {
                saida.append("MULTIPOLYGON (");
                lista(c, saida, LeitorGeometriaGeoJson::aneis);
                saida.append(')');
            }
            case "GeometryCollection" -> {
                // O Oracle le GEOMETRYCOLLECTION, mas uma feicao da
                // zona tratada tem que ser uma geometria so. Quem chama
                // trata o nulo como descarte com motivo.
                return null;
            }
            default -> {
                return null;
            }
        }
        return saida.toString();
    }

    private static void lista(JsonNode nos, StringBuilder saida,
                              java.util.function.BiConsumer<JsonNode, StringBuilder> como) {
        for (int i = 0; i < nos.size(); i++) {
            if (i > 0) {
                saida.append(", ");
            }
            como.accept(nos.get(i), saida);
        }
    }

    private static void aneis(JsonNode nos, StringBuilder saida) {
        saida.append('(');
        lista(nos, saida, LeitorGeometriaGeoJson::sequencia);
        saida.append(')');
    }

    private static void sequencia(JsonNode nos, StringBuilder saida) {
        saida.append('(');
        for (int i = 0; i < nos.size(); i++) {
            if (i > 0) {
                saida.append(", ");
            }
            par(nos.get(i), saida);
        }
        saida.append(')');
    }

    private static void parEntreParenteses(JsonNode no, StringBuilder saida) {
        saida.append('(');
        par(no, saida);
        saida.append(')');
    }

    // So X e Y: altitude e medida nao entram na zona tratada.
    private static void par(JsonNode no, StringBuilder saida) {
        numero(saida, no.get(0).asDouble());
        saida.append(' ');
        numero(saida, no.get(1).asDouble());
    }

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

    // As propriedades viram o mapa de atributos da feicao.
    public static Map<String, String> propriedades(JsonNode feicao) {
        var saida = new java.util.LinkedHashMap<String, String>();
        JsonNode p = feicao.path("properties");
        if (p == null || !p.isObject()) {
            return saida;
        }
        p.propertyStream().forEach(par ->
                saida.put(par.getKey(), par.getValue().isNull() ? "" : par.getValue().asString()));
        return saida;
    }
}