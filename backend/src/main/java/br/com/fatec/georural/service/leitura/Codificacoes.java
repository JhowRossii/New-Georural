package br.com.fatec.georural.service.leitura;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

// A codificacao do .dbf, decidida num lugar so.
//
// Estava escrita duas vezes, com padroes OPOSTOS: a validacao lia o CAR
// em UTF-8 e o tratamento lia o mesmo arquivo em Latin-1. O estrago
// ficou gravado: "Area Consolidada" entrou na zona tratada com C3 83 C2
// 81 no lugar de C3 81, porque o "A" acentuado foi lido como dois
// caracteres e regravado como quatro bytes. Atinge todo texto de toda
// camada sem .cpg -- tema, municipio, estado, nome da UC.
//
// A regra certa e a que a validacao ja tinha, com o raciocinio escrito:
// o .cpg e quem declara, e quando ele falta o padrao e UTF-8. IBGE, CNUC
// e IBAMA trazem "UTF-8" nele; o pacote do CAR nao tem .cpg e e UTF-8 de
// todo jeito. Latin-1 so entra quando o .cpg pede -- o contrario do
// padrao historico do formato.
public final class Codificacoes {

    private Codificacoes() {
    }

    public static Charset doDbf(Path cpg) {
        if (cpg == null) {
            return StandardCharsets.UTF_8;
        }
        try {
            String declarado = Files.readString(cpg, StandardCharsets.ISO_8859_1)
                    .trim().toUpperCase(Locale.ROOT);
            if (declarado.contains("1252") || declarado.contains("8859") || declarado.contains("LATIN")) {
                return StandardCharsets.ISO_8859_1;
            }
            return StandardCharsets.UTF_8;
        } catch (IOException falha) {
            return StandardCharsets.UTF_8;
        }
    }
}