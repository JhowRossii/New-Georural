package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import br.com.fatec.georural.dto.esquema.Nomes;
import br.com.fatec.georural.entity.TipoConjunto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

// Le o tip_esquema de um tipo de conjunto. E o leitor que a D6 do marco
// zero exige para a coluna poder existir.
@Component
public class LeitorDeEsquema {

    private static final Logger log = LoggerFactory.getLogger(LeitorDeEsquema.class);

    private final ObjectMapper json;

    public LeitorDeEsquema(ObjectMapper json) {
        this.json = json;
    }

    // Vazio quando o tipo ainda nao tem esquema -- hoje APP e BIOMA,
    // porque nao ha arquivo real dessas duas em maos. Quem chama trata
    // isso como "nao da para validar esquema", nao como erro: inventar
    // campo que nunca foi visto e o que o metodo do projeto proibe.
    public Optional<EsquemaDoTipo> ler(TipoConjunto tipo) {
        return ler(tipo.getCodigo(), tipo.getEsquema());
    }

    // Sobrecarga que recebe o texto solto: quem esta fora de uma
    // transacao nao pode segurar a entidade do tipo, e pega o esquema
    // junto dos outros dados da etapa.
    public Optional<EsquemaDoTipo> ler(String codigoDoTipo, String texto) {
        if (texto == null || texto.isBlank()) {
            return Optional.empty();
        }

        try {
            return Optional.of(json.readValue(texto, EsquemaDoTipo.class));
        } catch (RuntimeException falha) {
            // O CHECK ck_tipo_esquema_json garante que e JSON valido, mas
            // nao que tem a forma que esperamos. Esquema malformado nao
            // derruba a validacao inteira: ela segue sem conferir
            // esquema, e o lugar de reclamar e o log.
            log.error("O tip_esquema do tipo {} nao tem a forma esperada: {}",
                    codigoDoTipo, falha.toString());
            return Optional.empty();
        }
    }

    // A regra mora no esquema (dto.esquema.Nomes) porque a camada
    // precisa dela para se reconhecer. Aqui fica so o atalho, para os
    // pontos de chamada que ja existiam nao mudarem.
    public static String normalizar(String valor) {
        return Nomes.normalizar(valor);
    }

    public static boolean mesmoValor(String umLado, String outroLado) {
        return Nomes.mesmoValor(umLado, outroLado);
    }
}