package br.com.fatec.georural.entity;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// US#14: uma versao de regra de um indicador. Nunca editada depois de
// sair de rascunho -- mudanca cria versao nova, e o historico sao as
// proprias versoes. Por isso quase tudo e updatable = false.
@Entity
@Table(name = "REGRA_CALCULO")
@Getter
public class RegraCalculo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rec_id")
    private Long id;

    @Column(name = "rec_indicador", nullable = false, updatable = false, length = 10)
    private String indicador;

    @Column(name = "rec_versao", nullable = false, updatable = false)
    private Integer versao;

    @Column(name = "rec_descricao", nullable = false, updatable = false, length = 400)
    private String descricao;

    // A unica coluna que muda depois do nascimento, e so para promover.
    @Enumerated(EnumType.STRING)
    @Column(name = "rec_situacao", nullable = false, length = 12)
    private SituacaoRegra situacao;

    @Column(name = "rec_vigente_de", updatable = false)
    private LocalDate vigenteDe;

    @Generated(event = EventType.INSERT)
    @Column(name = "rec_criada_em", insertable = false, updatable = false)
    private Instant criadaEm;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usu_id", updatable = false)
    private Usuario autor;

    // Sem o cascade o save da regra gravaria a regra e jogaria os
    // parametros fora, em silencio. E eles tem que nascer junto:
    // o gatilho do banco congela o INSERT assim que a regra sai de
    // rascunho, entao nao ha segunda chance de acrescenta-los.
    @OneToMany(mappedBy = "regra", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<ParametroRegra> parametros = new ArrayList<>();

    protected RegraCalculo() {
    }

    public RegraCalculo(String indicador, Integer versao, String descricao,
                        LocalDate vigenteDe, Usuario autor) {
        this.indicador = indicador;
        this.versao = versao;
        this.descricao = descricao;
        this.vigenteDe = vigenteDe;
        this.autor = autor;
        this.situacao = SituacaoRegra.RASCUNHO;
    }

    public void promover() {
        this.situacao = SituacaoRegra.VIGENTE;
    }

    public void substituir() {
        this.situacao = SituacaoRegra.SUBSTITUIDA;
    }

    public boolean emRascunho() {
        return situacao == SituacaoRegra.RASCUNHO;
    }
}