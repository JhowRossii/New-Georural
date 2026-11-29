package br.com.fatec.georural.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.util.Arrays;
import java.util.List;

// Uma das dez camadas de entrada previstas no desafio. Dado de
// referencia: nasce na V004 e nao e cadastravel pela tela.
@Entity
@Table(name = "TIPO_CONJUNTO")
@Getter
public class TipoConjunto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "tip_id")
    private Long id;

    @Column(name = "tip_codigo", nullable = false, updatable = false, length = 30)
    private String codigo;

    @Column(name = "tip_nome", nullable = false, length = 120)
    private String nome;

    // Campos esperados do arquivo, em JSON. Hoje vazio para os dez
    // tipos: o esquema real de cada camada so e conhecido com o arquivo
    // da fonte em maos, e quem preenche e a US#08, na validacao.
    @Column(name = "tip_esquema")
    private String esquema;

    @Column(name = "tip_formatos", length = 100)
    private String formatos;

    @Column(name = "tip_indicadores", length = 60)
    private String indicadores;

    protected TipoConjunto() {
    }

    public List<String> listaDeFormatos() {
        return separar(formatos);
    }

    public List<String> listaDeIndicadores() {
        return separar(indicadores);
    }

    private static List<String> separar(String valor) {
        if (valor == null || valor.isBlank()) {
            return List.of();
        }
        return Arrays.stream(valor.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .toList();
    }
}
