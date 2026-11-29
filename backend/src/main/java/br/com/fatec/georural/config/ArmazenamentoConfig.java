package br.com.fatec.georural.config;

import com.oracle.bmc.ConfigFileReader;
import com.oracle.bmc.Region;
import com.oracle.bmc.auth.ConfigFileAuthenticationDetailsProvider;
import com.oracle.bmc.objectstorage.ObjectStorage;
import com.oracle.bmc.objectstorage.ObjectStorageClient;
import com.oracle.bmc.objectstorage.transfer.UploadConfiguration;
import com.oracle.bmc.objectstorage.transfer.UploadManager;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Cliente do data lake. A credencial vem do ~/.oci/config, perfil
// GEORURAL_APP -- nenhuma chave entra no repositorio nem em variavel de
// ambiente, e e o mesmo arquivo que o utilitario de linha de comando da
// OCI usa.
@Configuration
@EnableConfigurationProperties(LakeProperties.class)
public class ArmazenamentoConfig {

    @Bean
    public ObjectStorage clienteDoLake(LakeProperties lake) throws IOException {
        var arquivo = ConfigFileReader.parse(lake.ociConfigFile(), lake.ociProfile());

        return ObjectStorageClient.builder()
                .region(Region.fromRegionId(lake.region()))
                .build(new ConfigFileAuthenticationDetailsProvider(arquivo));
    }

    // Compartilhado de proposito: sem um executor informado, o
    // UploadManager cria um pool novo a cada arquivo enviado, e um lote
    // de dez arquivos abriria dez pools.
    @Bean(destroyMethod = "shutdown")
    public ExecutorService envioEmParalelo() {
        return Executors.newFixedThreadPool(4);
    }

    @Bean
    public UploadManager gerenciadorDeEnvio(ObjectStorage lake) {
        // Padroes da SDK: multipart acima de 128 MiB, 128 MiB por pedaco,
        // em paralelo. Servem bem para pacote do CAR.
        return new UploadManager(lake, UploadConfiguration.builder().build());
    }
}
