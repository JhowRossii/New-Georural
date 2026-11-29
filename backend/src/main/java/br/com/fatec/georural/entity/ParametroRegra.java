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

// Um parametro de uma regra. Congelado junto com ela: o gatilho do banco
// recusa ate INSERT depois que a regra sai de rascunho, senao daria para
// acrescentar parametro a uma regra ja usada num calculo.
@Entity
@Table(name = "PARAMETRO_REGRA")
@Getter
public class ParametroRegra {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "par_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rec_id", nullable = false, updatable = false)
    private RegraCalculo regra;

    @Column(name = "par_chave", nullable = false, updatable = false, length = 60)
    private String chave;

    @Column(name = "par_valor", nullable = false, updatable = false, length = 200)
    private String valor;

    @Column(name = "par_unidade", updatable = false, length = 20)
    private String unidade;

    @Column(name = "par_descricao", nullable = false, updatable = false, length = 400)
    private String descricao;

    protected ParametroRegra() {
    }

    public ParametroRegra(RegraCalculo regra, String chave, String valor,
                          String unidade, String descricao) {
        this.regra = regra;
        this.chave = chave;
        this.valor = valor;
        this.unidade = unidade;
        this.descricao = descricao;
    }
}