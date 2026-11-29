package br.com.fatec.georural.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

// Uma rodada de processamento de um arquivo. Todo o estado entre etapas
// vive aqui e na ETAPA_EXECUCAO -- nunca em memoria do processo.
@Entity
@Table(name = "EXECUCAO_PIPELINE")
@Getter
public class ExecucaoPipeline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "exe_id")
    private Long id;

    @Column(name = "exe_rodada", nullable = false, updatable = false, length = 60)
    private String rodada;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "con_id", nullable = false, updatable = false)
    private ConjuntoDados conjunto;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "arq_id", nullable = false, updatable = false)
    private ArquivoBruto arquivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usu_id", nullable = false, updatable = false)
    private Usuario abertaPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "exe_aberta_em", insertable = false, updatable = false)
    private Instant abertaEm;

    // A unica coluna mutavel da tabela. Encerrar libera o conjunto para
    // a rodada seguinte, pela via do indice unico sobre a expressao.
    @Column(name = "exe_encerrada_em")
    private Instant encerradaEm;

    protected ExecucaoPipeline() {
    }

    public ExecucaoPipeline(ConjuntoDados conjunto, ArquivoBruto arquivo, Usuario abertaPor) {
        this.conjunto = conjunto;
        this.arquivo = arquivo;
        this.abertaPor = abertaPor;
        this.rodada = identificador(conjunto.getId(), arquivo.getId());
    }

    // Deterministico de proposito: a mesma dupla conjunto e arquivo da
    // sempre o mesmo identificador. E o que faz pedir processamento duas
    // vezes encontrar a mesma rodada em vez de abrir outra.
    public static String identificador(Long conjuntoId, Long arquivoId) {
        return "georural-c" + conjuntoId + "-a" + arquivoId;
    }

    public boolean aberta() {
        return encerradaEm == null;
    }

    public void encerrar(Instant quando) {
        this.encerradaEm = quando;
    }

    public void reabrir() {
        this.encerradaEm = null;
    }
}
