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

// Quem produz o dado: IBAMA, INPE, IBGE, CAR e os demais orgaos.
@Entity
@Table(name = "FONTE_DO_DADO")
@Getter
public class FonteDoDado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fon_id")
    private Long id;

    // LAZY com consulta que faz join fetch na listagem. EAGER aqui
    // custaria uma consulta por fonte so para mostrar um nome.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usu_id", nullable = false, updatable = false)
    private Usuario cadastradaPor;

    @Column(name = "fon_nome", nullable = false, length = 120)
    private String nome;

    @Column(name = "fon_sigla", nullable = false, length = 20)
    private String sigla;

    @Enumerated(EnumType.STRING)
    @Column(name = "fon_esfera", nullable = false, length = 20)
    private Esfera esfera;

    @Column(name = "fon_url", length = 500)
    private String url;

    @Column(name = "fon_status", nullable = false, length = 1)
    private String status;

    // Preenchida pelo DEFAULT da tabela, em UTC. @Generated faz o
    // Hibernate reler o valor depois do insert, senao a resposta do
    // POST sairia com a data vazia e a tela mostraria um traco.
    @Generated(event = EventType.INSERT)
    @Column(name = "fon_data_cadastro", insertable = false, updatable = false)
    private Instant dataCadastro;

    protected FonteDoDado() {
    }

    public FonteDoDado(Usuario cadastradaPor, String nome, String sigla,
                       Esfera esfera, String url) {
        this.cadastradaPor = cadastradaPor;
        this.status = "S";
        alterar(nome, sigla, esfera, url);
    }

    public void alterar(String nome, String sigla, Esfera esfera, String url) {
        this.nome = nome;
        this.sigla = sigla;
        this.esfera = esfera;
        this.url = url;
    }

    public boolean ativa() {
        return "S".equals(status);
    }

    public void definirAtiva(boolean ativa) {
        this.status = ativa ? "S" : "N";
    }
}
