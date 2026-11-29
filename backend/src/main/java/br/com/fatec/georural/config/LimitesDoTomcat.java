package br.com.fatec.georural.config;

import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.TomcatConnectorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Limites do Tomcat que o envio de arquivo encosta.
//
// O Tomcat 11 limita o NUMERO de partes de um multipart (CVE-2025-48988).
// O padrao da 11.0.27 e 50, e esse padrao ja mudou de versao para versao
// -- era 10 quando o limite nasceu. Entao e fixado aqui, e em Java em vez
// de propriedade: propriedade com nome errado embaixo de server.tomcat e
// ignorada em silencio, e nos acreditariamos ter configurado.
//
// Nao fica ilimitado de proposito: o limite existe contra negacao de
// servico por milhares de partes. Mil partes atende um envio estadual e
// ainda assim mantem um teto.
@Configuration
public class LimitesDoTomcat {

    private static final int MAXIMO_DE_PARTES = 1000;

    // O cabecalho de cada parte carrega o nome do arquivo. ARQUIVO_BRUTO
    // aceita nome de 260 caracteres, e nome longo com acento chega
    // percent-encoded -- nos 512 bytes padrao isso encosta.
    private static final int MAXIMO_DO_CABECALHO_DA_PARTE = 2048;

    @Bean
    public TomcatConnectorCustomizer limitesDeMultipart() {
        return conector -> {
            conector.setMaxPartCount(MAXIMO_DE_PARTES);
            conector.setMaxPartHeaderSize(MAXIMO_DO_CABECALHO_DA_PARTE);
        };
    }
}
