package br.com.fatec.georural.config;

import com.oracle.bmc.objectstorage.ObjectStorage;
import com.oracle.bmc.objectstorage.requests.GetNamespaceRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// Pergunta o namespace a propria conta e compara com o configurado.
// Prova tres coisas de uma vez: a credencial do ~/.oci/config vale, a
// rede alcanca a OCI, e a conta e a que esperamos.
//
// Diferente do VerificadorDeRotasAuditadas, este NAO derruba a
// aplicacao. Rota de escrita sem auditoria e defeito de codigo, que nao
// deve subir nunca; lake fora do ar e dependencia externa, que nao pode
// impedir alguem de trabalhar no resto do sistema. Entao grita no log.
@Component
public class VerificadorDoLake {

    private static final Logger log = LoggerFactory.getLogger(VerificadorDoLake.class);

    private final ObjectStorage lake;
    private final LakeProperties config;

    public VerificadorDoLake(ObjectStorage lake, LakeProperties config) {
        this.lake = lake;
        this.config = config;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void conferir() {
        try {
            String namespace = lake.getNamespace(GetNamespaceRequest.builder().build()).getValue();

            if (!namespace.equals(config.namespace())) {
                log.error("Data lake: a conta responde o namespace '{}', mas o configurado e '{}'. "
                        + "Nada sera gravado no lugar certo ate isso bater.",
                        namespace, config.namespace());
                return;
            }

            log.info("Data lake conferido: namespace {}, regiao {}, buckets {} / {} / {} / {}.",
                    namespace, config.region(),
                    config.bucket().bruta(), config.bucket().quarentena(),
                    config.bucket().tratada(), config.bucket().publicada());

        } catch (RuntimeException falha) {
            log.error("Data lake inalcancavel na subida: {}. A aplicacao sobe, mas nenhum "
                    + "arquivo podera ser guardado.", falha.toString());
        }
    }
}
