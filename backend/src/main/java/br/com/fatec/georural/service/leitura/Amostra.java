package br.com.fatec.georural.service.leitura;

import java.util.List;
import java.util.Map;

// O que um leitor de formato entrega ao validador: a forma da camada e
// os registros que deu para ler dela.
//
// "amostra" e nao "conteudo" de proposito: um arquivo estadual tem
// centenas de milhares de registros, e a leitura para num teto. completa
// diz se parou antes do fim.
public record Amostra(
        String camada,
        String formato,
        Integer srs,
        String geometria,
        List<String> campos,
        Map<String, String> tiposDeclarados,
        List<Map<String, String>> registros,
        long totalDeRegistros,
        boolean completa,
        String ressalva,
        List<java.util.Set<String>> numerosNativosPorLinha) {

    public Amostra(String camada, String formato, Integer srs, String geometria,
                   List<String> campos, Map<String, String> tiposDeclarados,
                   List<Map<String, String>> registros, long totalDeRegistros,
                   boolean completa, String ressalva) {
        this(camada, formato, srs, geometria, campos, tiposDeclarados, registros,
                totalDeRegistros, completa, ressalva, List.of());
    }

    public boolean numeroNativo(String campo, int linha) {
        if ("SHP".equals(formato)) {
            return tiposDeclarados.entrySet().stream().anyMatch(e ->
                    e.getKey().equalsIgnoreCase(campo) && "NUMERO".equals(e.getValue()));
        }
        return linha > 0 && linha <= numerosNativosPorLinha.size()
                && numerosNativosPorLinha.get(linha - 1).stream().anyMatch(c -> c.equalsIgnoreCase(campo));
    }

    public static Amostra falha(String camada, String formato, String motivo) {
        return new Amostra(camada, formato, null, null, List.of(), Map.of(), List.of(),
                0, false, motivo);
    }

    public boolean temCampo(String nome) {
        return campos != null && campos.stream().anyMatch(c -> c.equalsIgnoreCase(nome));
    }
}
