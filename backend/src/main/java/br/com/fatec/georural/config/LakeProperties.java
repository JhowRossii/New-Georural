package br.com.fatec.georural.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

// As chaves georural.lake.* do application.properties. Elas ja existiam
// desde o inicio do projeto; ate agora nenhum codigo as lia.
@ConfigurationProperties(prefix = "georural.lake")
public record LakeProperties(
        String region,
        String namespace,
        Bucket bucket,
        String ociConfigFile,
        String ociProfile) {

    public record Bucket(String bruta, String quarentena, String tratada, String publicada) {
    }
}
