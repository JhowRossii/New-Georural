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

// Uma camada vinda de uma fonte: "embargos ambientais do IBAMA". E a
// unidade que se ingere, se versiona e se publica.
@Entity
@Table(name = "CONJUNTO_DADOS")
@Getter
public class ConjuntoDados {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "con_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fon_id", nullable = false, updatable = false)
    private FonteDoDado fonte;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tip_id", nullable = false, updatable = false)
    private TipoConjunto tipo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usu_id", nullable = false, updatable = false)
    private Usuario cadastradoPor;

    @Column(name = "con_nome", nullable = false, length = 160)
    private String nome;

    @Column(name = "con_descricao", length = 400)
    private String descricao;

    @Column(name = "con_srs", nullable = false)
    private Integer srs;

    @Enumerated(EnumType.STRING)
    @Column(name = "con_cobertura", nullable = false, length = 30)
    private Cobertura cobertura;

    @Enumerated(EnumType.STRING)
    @Column(name = "con_periodicidade", nullable = false, length = 20)
    private Periodicidade periodicidade;

    @Enumerated(EnumType.STRING)
    @Column(name = "con_forma_entrada", nullable = false, length = 10)
    private FormaEntrada formaEntrada;

    @Column(name = "con_api_endpoint", length = 500)
    private String apiEndpoint;

    @Enumerated(EnumType.STRING)
    @Column(name = "con_api_formato", length = 20)
    private FormatoApi apiFormato;

    @Enumerated(EnumType.STRING)
    @Column(name = "con_situacao", nullable = false, length = 15)
    private SituacaoConjunto situacao;

    @Generated(event = EventType.INSERT)
    @Column(name = "con_data_cadastro", insertable = false, updatable = false)
    private Instant dataCadastro;

    protected ConjuntoDados() {
    }

    // Nasce valendo: nao ha etapa de aprovacao entre cadastrar e usar.
    public ConjuntoDados(FonteDoDado fonte, TipoConjunto tipo, Usuario cadastradoPor,
                         String nome, String descricao, Integer srs, Cobertura cobertura,
                         Periodicidade periodicidade, FormaEntrada formaEntrada,
                         String apiEndpoint, FormatoApi apiFormato) {
        this.fonte = fonte;
        this.tipo = tipo;
        this.cadastradoPor = cadastradoPor;
        this.situacao = SituacaoConjunto.ATIVO;
        alterar(nome, descricao, srs, cobertura, periodicidade,
                formaEntrada, apiEndpoint, apiFormato);
    }

    public void alterar(String nome, String descricao, Integer srs, Cobertura cobertura,
                        Periodicidade periodicidade, FormaEntrada formaEntrada,
                        String apiEndpoint, FormatoApi apiFormato) {
        this.nome = nome;
        this.descricao = descricao;
        this.srs = srs;
        this.cobertura = cobertura;
        this.periodicidade = periodicidade;
        this.formaEntrada = formaEntrada;
        // Espelha ck_con_entrada_coerente: so UPLOAD zera os dois, e so
        // API ou AMBOS os guardam. Limpar aqui evita que uma troca de
        // forma de entrada deixe endereco orfao na linha.
        this.apiEndpoint = formaEntrada.buscaSozinho() ? apiEndpoint : null;
        this.apiFormato = formaEntrada.buscaSozinho() ? apiFormato : null;
    }

    public void moverPara(SituacaoConjunto destino) {
        if (!situacao.aceita(destino)) {
            throw new IllegalStateException(
                    "Um conjunto em " + situacao + " nao pode passar para " + destino + ".");
        }
        this.situacao = destino;
    }
}
