package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.esquema.CamadaEsperada;
import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.ExecucaoPipeline;
import br.com.fatec.georural.entity.MovimentacaoZona;
import br.com.fatec.georural.entity.Quarentena;
import br.com.fatec.georural.entity.Usuario;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ExecucaoPipelineRepository;
import br.com.fatec.georural.repository.MovimentacaoZonaRepository;
import br.com.fatec.georural.repository.QuarentenaRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// A parte transacional da validacao, e a fronteira onde o dado pessoal
// para.
//
// Decisao D-US08.1: o embargo do IBAMA traz cpf_cnpj_e e nome_embar em
// 82.789 dos 92.222 registros, e esta tabela alimenta uma TELA. Entao os
// campos que o tip_esquema marca como sensiveis sao removidos AQUI,
// antes do insert. Nao vao para a tabela, nao vao para a tela, nao vao
// para a auditoria. A zona bruta segue com o arquivo intocado, que e a
// prova do calculo.
@Service
public class RegistroDaQuarentena {

    private static final Logger log = LoggerFactory.getLogger(RegistroDaQuarentena.class);

    private final QuarentenaRepository quarentena;
    private final MovimentacaoZonaRepository movimentacoes;
    private final ExecucaoPipelineRepository execucoes;
    private final ArquivoBrutoRepository arquivos;
    private final UsuarioRepository usuarios;
    private final ObjectMapper json;

    public RegistroDaQuarentena(QuarentenaRepository quarentena,
                                MovimentacaoZonaRepository movimentacoes,
                                ExecucaoPipelineRepository execucoes,
                                ArquivoBrutoRepository arquivos,
                                UsuarioRepository usuarios,
                                ObjectMapper json) {
        this.quarentena = quarentena;
        this.movimentacoes = movimentacoes;
        this.execucoes = execucoes;
        this.arquivos = arquivos;
        this.usuarios = usuarios;
        this.json = json;
    }

    @Transactional
    public int gravar(Long execucaoId, Long arquivoId, Long usuarioId,
                      List<Reprovacao> reprovacoes, EsquemaDoTipo esquema) {

        ExecucaoPipeline execucao = execucoes.getReferenceById(execucaoId);
        ArquivoBruto arquivo = arquivos.getReferenceById(arquivoId);

        int apagadas = quarentena.apagarDaExecucao(execucaoId);
        if (apagadas > 0) {
            log.info("Quarentena da rodada {} refeita: {} linhas antigas descartadas.",
                    execucaoId, apagadas);
        }

        if (reprovacoes.isEmpty()) {
            return 0;
        }

        quarentena.saveAll(reprovacoes.stream()
                .map(r -> new Quarentena(execucao, arquivo, r.camada(), r.linha(), r.regra(),
                        r.campo(), r.valor(), r.motivo(), r.diagnostico(),
                        semCamposSensiveis(r, esquema)))
                .toList());

        // O evento de zona registra que PARTE do conteudo foi separada.
        // O objeto fisico nao e copiado para o bucket de quarentena de
        // proposito: o arquivo e imutavel e a quarentena e uma visao
        // sobre ele, nao outra versao dele. Copiar gigabytes para marcar
        // que dez linhas reprovaram seria duplicar dado para nada.
        Usuario responsavel = usuarios.getReferenceById(usuarioId);
        movimentacoes.save(new MovimentacaoZona(arquivo, responsavel, Zona.QUARENTENA,
                reprovacoes.size() + " registro(s) separado(s) em quarentena na validacao."));

        return reprovacoes.size();
    }

    // Serializa o registro reprovado SEM os campos sensiveis. Sem
    // placeholder e sem marca de omissao: o campo simplesmente nao
    // existe fora da zona bruta.
    private String semCamposSensiveis(Reprovacao reprovacao, EsquemaDoTipo esquema) {
        Map<String, String> registro = reprovacao.registro();
        if (registro == null || registro.isEmpty()) {
            return null;
        }

        CamadaEsperada camada = esquema == null ? null
                : esquema.camada(reprovacao.camada()).orElse(null);

        var limpo = new LinkedHashMap<String, String>();
        registro.forEach((chave, valor) -> {
            if (camada == null || !camada.sensivel(chave)) {
                limpo.put(chave, valor);
            }
        });

        if (limpo.isEmpty()) {
            return null;
        }
        try {
            return json.writeValueAsString(limpo);
        } catch (RuntimeException falha) {
            log.warn("Nao deu para serializar o registro reprovado: {}", falha.toString());
            return null;
        }
    }
}
