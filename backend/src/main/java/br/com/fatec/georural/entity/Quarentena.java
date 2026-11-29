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

// Um registro reprovado na validacao, com o motivo.
//
// O campo registro guarda o dado reprovado em JSON, JA SEM os campos
// que o tip_esquema marcou como sensiveis. Isso nao e detalhe: o
// embargo do IBAMA traz CPF em 82.789 dos 92.222 registros, e esta
// tabela alimenta uma TELA.
@Entity
@Table(name = "QUARENTENA")
@Getter
public class Quarentena {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qua_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exe_id", nullable = false, updatable = false)
    private ExecucaoPipeline execucao;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "arq_id", nullable = false, updatable = false)
    private ArquivoBruto arquivo;

    @Column(name = "qua_camada", updatable = false, length = 100)
    private String camada;

    @Column(name = "qua_linha", updatable = false)
    private Integer linha;

    @Enumerated(EnumType.STRING)
    @Column(name = "qua_regra", nullable = false, updatable = false, length = 40)
    private RegraDeValidacao regra;

    @Column(name = "qua_campo", updatable = false, length = 60)
    private String campo;

    @Column(name = "qua_valor", updatable = false, length = 500)
    private String valor;

    @Column(name = "qua_motivo", nullable = false, updatable = false, length = 500)
    private String motivo;

    @Column(name = "qua_diagnostico", updatable = false, length = 300)
    private String diagnostico;

    @Column(name = "qua_registro", updatable = false)
    private String registro;

    @Generated(event = EventType.INSERT)
    @Column(name = "qua_detectado_em", insertable = false, updatable = false)
    private Instant detectadoEm;

    protected Quarentena() {
    }

    public Quarentena(ExecucaoPipeline execucao, ArquivoBruto arquivo, String camada,
                      Integer linha, RegraDeValidacao regra, String campo, String valor,
                      String motivo, String diagnostico, String registro) {
        this.execucao = execucao;
        this.arquivo = arquivo;
        this.camada = camada;
        this.linha = linha;
        this.regra = regra;
        this.campo = campo;
        this.valor = valor;
        this.motivo = motivo;
        this.diagnostico = diagnostico;
        this.registro = registro;
    }
}
