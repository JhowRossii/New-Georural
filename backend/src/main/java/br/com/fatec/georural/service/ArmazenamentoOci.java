package br.com.fatec.georural.service;

import br.com.fatec.georural.config.LakeProperties;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import com.oracle.bmc.model.BmcException;
import com.oracle.bmc.objectstorage.ObjectStorage;
import com.oracle.bmc.objectstorage.requests.GetObjectRequest;
import com.oracle.bmc.objectstorage.requests.PutObjectRequest;
import com.oracle.bmc.objectstorage.transfer.UploadManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Path;

@Service
public class ArmazenamentoOci implements ArmazenamentoDeObjetos {

    private static final Logger log = LoggerFactory.getLogger(ArmazenamentoOci.class);

    private final ObjectStorage lake;
    private final UploadManager envio;
    private final LakeProperties config;

    public ArmazenamentoOci(ObjectStorage lake, UploadManager envio, LakeProperties config) {
        this.lake = lake;
        this.envio = envio;
        this.config = config;
    }

    @Override
    public void guardar(Zona zona, String chave, Path arquivo, String tipoDeConteudo) {
        var pedido = PutObjectRequest.builder()
                .namespaceName(config.namespace())
                .bucketName(bucket(zona))
                .objectName(chave)
                .contentType(tipoDeConteudo)
                .build();

        // O UploadManager decide sozinho entre um PUT unico e multipart,
        // pelo tamanho. Acima de 128 MiB ele parte o objeto e sobe os
        // pedacos em paralelo, e aborta o que sobrou se algum falhar.
        var upload = UploadManager.UploadRequest.builder(arquivo.toFile())
                .allowOverwrite(true)
                .build(pedido);

        try {
            envio.upload(upload);
            log.info("Guardado em {}/{}", bucket(zona), chave);
        } catch (BmcException falha) {
            log.error("Falha ao guardar {}/{}: {}", bucket(zona), chave, falha.getMessage(), falha);
            throw new RegraDeNegocioException(
                    "Nao foi possivel guardar o arquivo no data lake.");
        }
    }

    @Override
    public InputStream abrir(Zona zona, String chave) {
        try {
            return lake.getObject(GetObjectRequest.builder()
                    .namespaceName(config.namespace())
                    .bucketName(bucket(zona))
                    .objectName(chave)
                    .build()).getInputStream();
        } catch (BmcException falha) {
            log.error("Falha ao ler {}/{}: {}", bucket(zona), chave, falha.getMessage(), falha);
            throw new RegraDeNegocioException(
                    "Nao foi possivel ler o arquivo no data lake.");
        }
    }

    private String bucket(Zona zona) {
        return switch (zona) {
            case BRUTA -> config.bucket().bruta();
            case QUARENTENA -> config.bucket().quarentena();
            case TRATADA -> config.bucket().tratada();
            case PUBLICADA -> config.bucket().publicada();
        };
    }
}
