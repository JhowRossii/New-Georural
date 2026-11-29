package br.com.fatec.georural.controller;

import br.com.fatec.georural.config.Auditavel;
import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.QuarentenaResumo;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.security.UsuarioAutenticado;
import br.com.fatec.georural.service.EtapaQualidade;
import br.com.fatec.georural.service.EtapaTratamento;
import br.com.fatec.georural.service.EtapaValidacao;
import br.com.fatec.georural.service.Ingestao;
import br.com.fatec.georural.service.Inventario;
import br.com.fatec.georural.service.Pipeline;
import br.com.fatec.georural.service.QuarentenaService;
import br.com.fatec.georural.service.Rodadas;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

// A rodada e as etapas dela. US#03.3, o contrato da M2.2 e a cadeia da
// US#10.
//
// A consulta por identificador existe por um motivo concreto: e ela que
// permite a etapa seguinte rodar em outro processo, depois de um
// reinicio, sabendo so o identificador da rodada. Se esta rota nao
// bastasse, existiria estado fora do banco.
@RestController
@RequestMapping("/api/v1/rodadas")
public class RodadaController {

    private final Rodadas rodadas;
    private final Ingestao ingestao;
    private final Inventario inventario;
    private final EtapaValidacao validacao;
    private final EtapaTratamento tratamento;
    private final EtapaQualidade qualidade;
    private final QuarentenaService quarentena;
    private final Pipeline pipeline;

    public RodadaController(Rodadas rodadas, Ingestao ingestao, Inventario inventario,
                            EtapaValidacao validacao, QuarentenaService quarentena,
                            EtapaTratamento tratamento, EtapaQualidade qualidade,
                            Pipeline pipeline) {
        this.rodadas = rodadas;
        this.ingestao = ingestao;
        this.inventario = inventario;
        this.validacao = validacao;
        this.quarentena = quarentena;
        this.tratamento = tratamento;
        this.qualidade = qualidade;
        this.pipeline = pipeline;
    }

    // US#08.6 -- o que esta rodada separou em quarentena, paginado.
    // Aberto aos cinco perfis: o auditor precisa ver o que reprovou sem
    // poder disparar nada. Os campos sensiveis nao estao aqui -- foram
    // removidos na gravacao, nao na exibicao.
    @GetMapping("/{rodada}/quarentena")
    public Pagina<QuarentenaResumo> quarentena(@PathVariable String rodada,
                                               @RequestParam(required = false) Integer pagina,
                                               @RequestParam(required = false) Integer tamanho) {
        return quarentena.daRodada(rodada, pagina, tamanho);
    }

    @GetMapping("/{rodada}")
    public RodadaResponse consultar(@PathVariable String rodada) {
        return rodadas.estado(rodada);
    }

    // US#10: as etapas automaticas numa chamada so, na ordem, parando na
    // primeira que nao deixa seguir. A publicacao fica de fora porque e
    // decisao do gestor (US#15), e o calculo porque exige escolher
    // indicador e camadas.
    @PostMapping("/{rodada}/executar")
    @Auditavel(entidade = "EXECUCAO_PIPELINE")
    public Pipeline.Resultado executarCadeia(@PathVariable String rodada,
                                             @AuthenticationPrincipal UsuarioAutenticado autenticado) {
        var resultado = pipeline.executar(rodada, autenticado.id());
        ContextoDeAuditoria.depois(resultado);
        return resultado;
    }

    @PostMapping("/{rodada}/etapas/{etapa}/reexecutar")
    @Auditavel(entidade = "ETAPA_EXECUCAO")
    public RodadaResponse reexecutar(@PathVariable String rodada,
                                     @PathVariable String etapa,
                                     @AuthenticationPrincipal UsuarioAutenticado autenticado) {

        Etapa alvo = etapaValida(etapa);
        RodadaResponse estado = rodarEtapa(alvo, rodada, autenticado.id());
        ContextoDeAuditoria.depois(estado);
        return estado;
    }

    @PostMapping("/{rodada}/encerrar")
    @Auditavel(entidade = "EXECUCAO_PIPELINE")
    public RodadaResponse encerrar(@PathVariable String rodada) {
        var execucao = rodadas.encerrar(rodada);
        ContextoDeAuditoria.registro(execucao.getId());
        return rodadas.estado(rodada);
    }

    // Cada etapa so pode ser reexecutada se tiver quem a execute. Sem
    // isto, reexecutar uma etapa sem dono abriria uma tentativa
    // EM_ANDAMENTO que ninguem encerraria nunca -- e a rodada ficaria
    // presa num estado que nao corresponde a nada.
    private RodadaResponse rodarEtapa(Etapa etapa, String rodada, Long usuarioId) {
        return switch (etapa) {
            case INGESTAO -> {
                // Reexecutar a ingestao reconta o pacote de proposito: e
                // o caminho para refazer um inventario que saiu
                // incompleto, sem precisar reenviar o arquivo.
                var alvo = rodadas.exigir(rodada);
                yield ingestao.reexecutar(rodada, usuarioId,
                        inventario.refazer(alvo.getArquivo().getId()));
            }
            case VALIDACAO -> validacao.executar(rodada, usuarioId);
            case TRATAMENTO -> tratamento.executar(rodada, usuarioId);
            case QUALIDADE -> qualidade.executar(rodada, usuarioId);

            // O calculo roda, mas nao por aqui: ele exige indicador,
            // camada medida e rodada do insumo. Reexecutar "o calculo"
            // sem dizer qual seria inventar parametro, e parametro
            // inventado vira numero errado publicado.
            case CALCULO -> throw new RegraDeNegocioException(
                    "O calculo nao se reexecuta por esta rota: ele precisa do indicador e das "
                    + "camadas. Use POST /api/v1/rodadas/" + rodada
                    + "/indicadores/{sigla}/calcular, ou .../indicadores/iae.");

            // Publicar de novo e recusado pelo gatilho de imutabilidade,
            // e isso e a promessa da US#15. Para um numero novo, calcule
            // uma versao nova e publique essa.
            case PUBLICACAO -> throw new RegraDeNegocioException(
                    "A publicacao nao se reexecuta: versao publicada e imutavel. "
                    + "Calcule uma versao nova e publique ela, em POST /api/v1/versoes/{id}/publicar.");
        };
    }

    private static Etapa etapaValida(String nome) {
        try {
            return Etapa.valueOf(nome.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException desconhecida) {
            throw new RegraDeNegocioException("Nao existe a etapa \"" + nome + "\". As etapas sao: "
                    + Arrays.stream(Etapa.values()).map(Enum::name).collect(Collectors.joining(", ")) + ".");
        }
    }
}