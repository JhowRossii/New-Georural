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

// Um arquivo encontrado dentro de um pacote recebido. Imutavel como o
// ArquivoBruto, pela mesma razao: e o retrato de um fato passado.
@Entity
@Table(name = "ITEM_DO_PACOTE")
@Getter
public class ItemDoPacote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "itp_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "arq_id", nullable = false, updatable = false)
    private ArquivoBruto arquivo;

    @Column(name = "itp_caminho", nullable = false, updatable = false, length = 700)
    private String caminho;

    @Column(name = "itp_nivel", nullable = false, updatable = false)
    private Integer nivel;

    @Column(name = "itp_formato", updatable = false, length = 20)
    private String formato;

    @Column(name = "itp_tamanho_bytes", updatable = false)
    private Long tamanhoBytes;

    @Generated(event = EventType.INSERT)
    @Column(name = "itp_registrado_em", insertable = false, updatable = false)
    private Instant registradoEm;

    protected ItemDoPacote() {
    }

    public ItemDoPacote(ArquivoBruto arquivo, String caminho, int nivel,
                        String formato, Long tamanhoBytes) {
        this.arquivo = arquivo;
        this.caminho = caminho;
        this.nivel = nivel;
        this.formato = formato;
        this.tamanhoBytes = tamanhoBytes;
    }
}
