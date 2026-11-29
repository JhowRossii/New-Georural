package br.com.fatec.georural.entity;

// As regras que a validacao sabe aplicar. O dominio fica aqui e nao em
// CHECK no banco, ao contrario dos outros dominios deste projeto: esta
// lista cresce a cada formato e a cada fonte nova, e exigir migracao por
// regra viraria burocracia sem ganho.
//
// A frase de cada regra e o que o usuario le na tela da quarentena.
public enum RegraDeValidacao {

    CAMADA_AUSENTE("O arquivo nao traz uma camada que este tipo exige"),
    NAO_FOI_POSSIVEL_LER("A camada nao pode ser lida"),
    CAMPO_AUSENTE("A camada nao tem um campo que este tipo exige"),
    TIPO_INESPERADO("O campo veio com outro tipo de dado"),
    VALOR_OBRIGATORIO_VAZIO("Um campo obrigatorio chegou vazio"),
    FORA_DO_DOMINIO("O valor nao esta entre os valores conhecidos do campo"),
    FORA_DA_FAIXA("O numero esta fora da faixa aceita"),
    TAMANHO_EXCEDIDO("O texto e mais longo que o campo aceita"),
    FORMATO_INVALIDO("O valor nao tem o formato que o campo exige"),
    NUMERO_AMBIGUO("O numero pode ser lido de duas formas diferentes"),
    SEM_GEORREFERENCIA("O registro nao tem coordenada"),
    COORDENADA_FORA("A coordenada cai fora do territorio brasileiro"),
    SRS_INESPERADO("O arquivo esta em outro sistema de referencia"),
    GEOMETRIA_INESPERADA("A geometria nao e do tipo que este tipo de conjunto espera");

    private final String frase;

    RegraDeValidacao(String frase) {
        this.frase = frase;
    }

    public String frase() {
        return frase;
    }
}
