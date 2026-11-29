package br.com.fatec.georural.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

// Uma TENTATIVA de uma etapa. Reexecutar cria tentativa nova em vez de
// sobrescrever: a que falhou continua no banco, com a mensagem dela.
@Entity
@Table(name = "ETAPA_EXECUCAO")
@Getter
public class EtapaExecucao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "eta_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exe_id", nullable = false, updatable = false)
    private ExecucaoPipeline execucao;

    @Enumerated(EnumType.STRING)
    @Column(name = "eta_nome", nullable = false, updatable = false, length = 20)
    private Etapa nome;

    @Column(name = "eta_tentativa", nullable = false, updatable = false)
    private Integer tentativa;

    @Enumerated(EnumType.STRING)
    @Column(name = "eta_situacao", nullable = false, length = 14)
    private SituacaoEtapa situacao;

    @Column(name = "eta_mensagem", length = 400)
    private String mensagem;

    // O que a etapa seguinte precisa, em JSON. E por aqui que o estado
    // passa de uma etapa para a outra -- nunca por campo de objeto que
    // morre com o processo.
    @Column(name = "eta_resultado")
    private String resultado;

    @Generated(event = EventType.INSERT)
    @Column(name = "eta_iniciada_em", insertable = false, updatable = false)
    private Instant iniciadaEm;

    @Column(name = "eta_encerrada_em")
    private Instant encerradaEm;

    protected EtapaExecucao() {
    }

    public EtapaExecucao(ExecucaoPipeline execucao, Etapa nome, int tentativa) {
        this.execucao = execucao;
        this.nome = nome;
        this.tentativa = tentativa;
        this.situacao = SituacaoEtapa.EM_ANDAMENTO;
    }

    // Situacao e instante de encerramento andam juntos, sempre. O CHECK
    // ck_eta_encerrada recusa a linha se divergirem, entao nao existe
    // caminho que grave um sem o outro.
    public void encerrar(SituacaoEtapa situacao, String mensagem, String resultado, Instant quando) {
        if (!situacao.encerrada()) {
            throw new IllegalArgumentException(
                    "Encerrar uma etapa exige uma situacao final, e nao " + situacao + ".");
        }
        this.situacao = situacao;
        this.mensagem = mensagem;
        this.resultado = resultado;
        this.encerradaEm = quando;
    }
}
