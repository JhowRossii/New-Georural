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

// Um arquivo como ele chegou. Toda coluna e updatable = false: depois de
// gravado, o registro nao muda. E essa imutabilidade que sustenta a
// promessa da US#07 -- provar que o calculo usou o que foi recebido.
@Entity
@Table(name = "ARQUIVO_BRUTO")
@Getter
public class ArquivoBruto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "arq_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "con_id", nullable = false, updatable = false)
    private ConjuntoDados conjunto;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usu_id", nullable = false, updatable = false)
    private Usuario enviadoPor;

    @Column(name = "arq_nome_original", nullable = false, updatable = false, length = 260)
    private String nomeOriginal;

    @Column(name = "arq_hash", nullable = false, updatable = false, length = 64)
    private String hash;

    @Column(name = "arq_tamanho_bytes", nullable = false, updatable = false)
    private Long tamanhoBytes;

    @Column(name = "arq_tipo_conteudo", updatable = false, length = 120)
    private String tipoConteudo;

    @Column(name = "arq_competencia", nullable = false, updatable = false, length = 7)
    private String competencia;

    @Column(name = "arq_chave_objeto", nullable = false, updatable = false, length = 500)
    private String chaveObjeto;

    @Generated(event = EventType.INSERT)
    @Column(name = "arq_recebido_em", insertable = false, updatable = false)
    private Instant recebidoEm;

    protected ArquivoBruto() {
    }

    public ArquivoBruto(ConjuntoDados conjunto, Usuario enviadoPor, String nomeOriginal,
                        String hash, long tamanhoBytes, String tipoConteudo,
                        String competencia, String chaveObjeto) {
        this.conjunto = conjunto;
        this.enviadoPor = enviadoPor;
        this.nomeOriginal = nomeOriginal;
        this.hash = hash;
        this.tamanhoBytes = tamanhoBytes;
        this.tipoConteudo = tipoConteudo;
        this.competencia = competencia;
        this.chaveObjeto = chaveObjeto;
    }
}
