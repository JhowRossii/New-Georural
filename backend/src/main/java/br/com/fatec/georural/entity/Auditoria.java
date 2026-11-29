package br.com.fatec.georural.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

// Uma linha por acao. Grava usu_id direto, sem relacao com Usuario: a
// auditoria so precisa do numero, e carregar a entidade a cada registro
// seria uma consulta a mais em toda escrita do sistema.
@Entity
@Table(name = "AUDITORIA")
@Getter
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "aud_id")
    private Long id;

    @Column(name = "usu_id", nullable = false, updatable = false)
    private Long usuarioId;

    // Nome congelado no momento da acao. Se a pessoa for renomeada
    // depois, a trilha continua dizendo quem era quando agiu.
    @Column(name = "aud_usuario_nome", nullable = false, updatable = false, length = 120)
    private String usuarioNome;

    @Column(name = "aud_operacao", nullable = false, updatable = false, length = 20)
    private String operacao;

    @Column(name = "aud_entidade_afetada", nullable = false, updatable = false, length = 30)
    private String entidadeAfetada;

    @Column(name = "aud_registro_id", updatable = false)
    private Long registroId;

    @Column(name = "aud_dados_antigos", updatable = false)
    private String dadosAntigos;

    @Column(name = "aud_dados_novos", updatable = false)
    private String dadosNovos;

    @Column(name = "aud_origem", nullable = false, updatable = false, length = 10)
    private String origem;

    @Column(name = "aud_ip_origem", updatable = false, length = 45)
    private String ipOrigem;

    @Column(name = "aud_rota", updatable = false, length = 200)
    private String rota;

    @Column(name = "aud_resultado", updatable = false)
    private Integer resultado;

    @Column(name = "aud_correlacao", updatable = false, length = 20)
    private String correlacao;

    // Preenchida pelo DEFAULT da tabela, em UTC.
    @Column(name = "aud_data_hora", insertable = false, updatable = false)
    private Instant dataHora;

    protected Auditoria() {
    }

    // Construtor unico e com tudo obrigatorio de proposito: nao existe
    // caminho para criar registro de auditoria pela metade.
    public Auditoria(Long usuarioId, String usuarioNome, Operacao operacao,
                     String entidadeAfetada, Long registroId,
                     String dadosAntigos, String dadosNovos,
                     Origem origem, String ipOrigem,
                     String rota, int resultado, String correlacao) {

        if (usuarioId == null || usuarioNome == null || usuarioNome.isBlank()) {
            throw new IllegalArgumentException(
                    "Auditoria sem responsavel identificado. Ator nulo nao e ator.");
        }

        this.usuarioId = usuarioId;
        this.usuarioNome = usuarioNome;
        this.operacao = operacao.name();
        this.entidadeAfetada = entidadeAfetada;
        this.registroId = registroId;
        this.dadosAntigos = dadosAntigos;
        this.dadosNovos = dadosNovos;
        this.origem = origem.name();
        this.ipOrigem = ipOrigem;
        this.rota = rota;
        this.resultado = resultado;
        this.correlacao = correlacao;
    }
}
