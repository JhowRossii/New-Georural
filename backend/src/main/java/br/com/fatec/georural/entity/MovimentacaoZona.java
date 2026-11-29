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

// Uma chegada de um arquivo a uma zona. A trajetoria da US#33 e a
// sequencia dessas linhas, por arquivo, em ordem de tempo -- a zona de
// origem e a da linha anterior, entao nao precisa de coluna propria.
@Entity
@Table(name = "MOVIMENTACAO_ZONA")
@Getter
public class MovimentacaoZona {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mov_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "arq_id", nullable = false, updatable = false)
    private ArquivoBruto arquivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usu_id", nullable = false, updatable = false)
    private Usuario responsavel;

    @Enumerated(EnumType.STRING)
    @Column(name = "mov_zona", nullable = false, updatable = false, length = 12)
    private Zona zona;

    @Column(name = "mov_detalhe", updatable = false, length = 400)
    private String detalhe;

    @Generated(event = EventType.INSERT)
    @Column(name = "mov_ocorrido_em", insertable = false, updatable = false)
    private Instant ocorridoEm;

    protected MovimentacaoZona() {
    }

    public MovimentacaoZona(ArquivoBruto arquivo, Usuario responsavel, Zona zona, String detalhe) {
        this.arquivo = arquivo;
        this.responsavel = responsavel;
        this.zona = zona;
        this.detalhe = detalhe;
    }
}
