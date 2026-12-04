package br.com.fatec.georural.service.leitura;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Le GeoJSON com o Jackson que ja esta no projeto. Zero dependencia
// nova: GeoJSON e JSON com uma convencao de nomes.
@Component
public class LeitorGeoJson {

    // readTree carrega o documento inteiro. Acima deste tamanho a leitura
    // e recusada com ressalva em vez de derrubar a aplicacao por memoria
    // -- recorte de GeoJSON costuma ser pequeno, e quando nao e, o lugar
    // dele e um formato que se le em streaming.
    private static final long TETO_DE_BYTES = 256L * 1024 * 1024;

    private final ObjectMapper json;

    public LeitorGeoJson(ObjectMapper json) {
        this.json = json;
    }

    public record Colecao(String tipo, Integer epsg, String geometria,
                          List<String> propriedades,
                          List<Map<String, String>> registros,
                          long total, boolean completa,
                          Double lonMin, Double latMin, Double lonMax, Double latMax,
                          List<java.util.Set<String>> numerosNativosPorLinha) {
    }

    public Colecao ler(Path arquivo, int tetoDeRegistros) throws IOException {
        long tamanho = Files.size(arquivo);
        if (tamanho > TETO_DE_BYTES) {
            throw new IOException("O GeoJSON tem " + (tamanho / 1024 / 1024)
                    + " MB e esta versao le ate " + (TETO_DE_BYTES / 1024 / 1024) + " MB.");
        }

        JsonNode raiz;
        try (var entrada = Files.newInputStream(arquivo)) {
            raiz = json.readTree(entrada);
        } catch (RuntimeException falha) {
            throw new IOException("O arquivo nao e um JSON valido: " + falha.getMessage());
        }

        String tipo = texto(raiz.get("type"));
        JsonNode feicoes = raiz.get("features");

        if (feicoes == null || !feicoes.isArray()) {
            // Feicao solta tambem e GeoJSON valido. Trata como colecao de
            // uma, em vez de recusar o arquivo.
            if ("Feature".equalsIgnoreCase(tipo)) {
                return umaFeicao(raiz, tipo);
            }
            throw new IOException("O GeoJSON nao tem a lista \"features\" e nao e uma feicao solta.");
        }

        var propriedades = new ArrayList<String>();
        var registros = new ArrayList<Map<String, String>>();
        var numeros = new ArrayList<java.util.Set<String>>();
        var caixa = new Caixa();
        String geometria = null;

        for (JsonNode feicao : feicoes) {
            if (geometria == null) {
                geometria = nomeDaGeometria(feicao.path("geometry").get("type"));
            }
            caixa.absorver(feicao.path("geometry").get("coordinates"));

            if (registros.size() < tetoDeRegistros) {
                var registro = propriedadesDe(feicao.get("properties"));
                registro.keySet().forEach(k -> {
                    if (!propriedades.contains(k)) {
                        propriedades.add(k);
                    }
                });
                registros.add(registro);
                numeros.add(numerosNativos(feicao.get("properties")));
            }
        }

        return new Colecao(tipo, epsg(raiz), geometria, propriedades, registros,
                feicoes.size(), registros.size() >= feicoes.size(),
                caixa.lonMin, caixa.latMin, caixa.lonMax, caixa.latMax, numeros);
    }

    private Colecao umaFeicao(JsonNode feicao, String tipo) {
        var caixa = new Caixa();
        caixa.absorver(feicao.path("geometry").get("coordinates"));
        var registro = propriedadesDe(feicao.get("properties"));

        return new Colecao(tipo, epsg(feicao),
                nomeDaGeometria(feicao.path("geometry").get("type")),
                new ArrayList<>(registro.keySet()), List.of(registro), 1, true,
                caixa.lonMin, caixa.latMin, caixa.lonMax, caixa.latMax, List.of(numerosNativos(feicao.get("properties"))));
    }

    private static java.util.Set<String> numerosNativos(JsonNode propriedades) {
        var campos = new java.util.HashSet<String>();
        if (propriedades != null && propriedades.isObject()) {
            propriedades.propertyStream().forEach(p -> {
                if (p.getValue().isNumber()) campos.add(p.getKey());
            });
        }
        return campos;
    }

    private static Map<String, String> propriedadesDe(JsonNode propriedades) {
        var registro = new LinkedHashMap<String, String>();
        if (propriedades == null || !propriedades.isObject()) {
            return registro;
        }
        propriedades.propertyStream().forEach(par ->
                registro.put(par.getKey(), par.getValue().isNull() ? "" : par.getValue().asString()));
        return registro;
    }

    // O GeoJSON moderno (RFC 7946) e sempre WGS 84 e nao declara CRS. O
    // antigo declarava, e as fontes brasileiras ainda exportam assim --
    // entao quando ha declaracao, ela manda.
    private static Integer epsg(JsonNode raiz) {
        JsonNode nome = raiz.path("crs").path("properties").get("name");
        String texto = texto(nome);
        if (texto == null) {
            return null;
        }
        int ultimo = texto.lastIndexOf(':');
        try {
            return Integer.valueOf(texto.substring(ultimo + 1).trim());
        } catch (RuntimeException naoEraNumero) {
            return LeitorPrj.epsg(texto);
        }
    }

    private static String nomeDaGeometria(JsonNode tipo) {
        String texto = texto(tipo);
        if (texto == null) {
            return null;
        }
        return switch (texto.toUpperCase(Locale.ROOT)) {
            case "POINT", "MULTIPOINT" -> "PONTO";
            case "LINESTRING", "MULTILINESTRING" -> "LINHA";
            case "POLYGON", "MULTIPOLYGON" -> "POLIGONO";
            default -> "DESCONHECIDO";
        };
    }

    private static String texto(JsonNode no) {
        return no == null || no.isNull() ? null : no.asString();
    }

    // Percorre a arvore de coordenadas sem saber a profundidade: ponto,
    // linha, poligono e multipoligono so diferem em quantos niveis de
    // lista ha antes do par de numeros.
    private static final class Caixa {
        private Double lonMin, latMin, lonMax, latMax;

        void absorver(JsonNode coordenadas) {
            if (coordenadas == null || !coordenadas.isArray() || coordenadas.isEmpty()) {
                return;
            }
            if (coordenadas.get(0).isNumber() && coordenadas.size() >= 2) {
                marcar(coordenadas.get(0).asDouble(), coordenadas.get(1).asDouble());
                return;
            }
            coordenadas.forEach(this::absorver);
        }

        void marcar(double lon, double lat) {
            lonMin = lonMin == null ? lon : Math.min(lonMin, lon);
            lonMax = lonMax == null ? lon : Math.max(lonMax, lon);
            latMin = latMin == null ? lat : Math.min(latMin, lat);
            latMax = latMax == null ? lat : Math.max(latMax, lat);
        }
    }
}
