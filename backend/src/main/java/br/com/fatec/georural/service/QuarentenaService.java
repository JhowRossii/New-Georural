package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.QuarentenaResumo;
import br.com.fatec.georural.entity.Quarentena;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.QuarentenaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

// Consulta da quarentena. US#08.6.
@Service
public class QuarentenaService {

    private static final Logger log = LoggerFactory.getLogger(QuarentenaService.class);

    private static final int TAMANHO_PADRAO = 20;
    private static final int TAMANHO_MAXIMO = 200;

    private final QuarentenaRepository quarentena;
    private final ArquivoBrutoRepository arquivos;
    private final Rodadas rodadas;
    private final ObjectMapper json;

    public QuarentenaService(QuarentenaRepository quarentena, ArquivoBrutoRepository arquivos,
                             Rodadas rodadas, ObjectMapper json) {
        this.quarentena = quarentena;
        this.arquivos = arquivos;
        this.rodadas = rodadas;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Pagina<QuarentenaResumo> doArquivo(Long arquivoId, Integer pagina, Integer tamanho) {
        if (!arquivos.existsById(arquivoId)) {
            throw new RegistroNaoEncontradoException("O arquivo", arquivoId);
        }
        return Pagina.de(quarentena.findByArquivo_Id(arquivoId, pedido(pagina, tamanho)),
                this::comoResumo);
    }

    @Transactional(readOnly = true)
    public Pagina<QuarentenaResumo> daRodada(String rodada, Integer pagina, Integer tamanho) {
        var execucao = rodadas.exigir(rodada);
        return Pagina.de(quarentena.findByExecucao_Id(execucao.getId(), pedido(pagina, tamanho)),
                this::comoResumo);
    }

    private PageRequest pedido(Integer pagina, Integer tamanho) {
        int quantas = tamanho == null || tamanho < 1 ? TAMANHO_PADRAO
                : Math.min(tamanho, TAMANHO_MAXIMO);

        // Agrupado por camada e regra, e nao por instante: quem abre a
        // tela quer ver o defeito que domina, nao a ordem em que a
        // varredura aconteceu.
        return PageRequest.of(pagina == null || pagina < 0 ? 0 : pagina, quantas,
                Sort.by(Sort.Order.asc("camada"), Sort.Order.asc("regra"), Sort.Order.asc("linha")));
    }

    private QuarentenaResumo comoResumo(Quarentena linha) {
        return new QuarentenaResumo(
                linha.getId(), linha.getCamada(), linha.getLinha(),
                linha.getRegra().name(), linha.getRegra().frase(),
                linha.getCampo(), linha.getValor(), linha.getMotivo(), linha.getDiagnostico(),
                comoMapa(linha.getRegistro()), linha.getDetectadoEm());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> comoMapa(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return json.readValue(texto, LinkedHashMap.class);
        } catch (RuntimeException falha) {
            log.error("Registro de quarentena gravado em formato invalido: {}", falha.toString());
            return null;
        }
    }
}
