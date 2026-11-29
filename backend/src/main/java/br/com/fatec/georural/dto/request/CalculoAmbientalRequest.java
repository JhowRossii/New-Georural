package br.com.fatec.georural.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

// O pedido de calculo de ICV, IRL, ISAP, IDESMAT, IFC ou IAPP.
//
// As camadas vem explicitas, pela mesma razao do IAE: o pacote do CAR
// traz quatro ou cinco e adivinhar qual e qual seria chute. Quem chama
// descobre os nomes no GET /rodadas/{rodada}/tratamento.
public record CalculoAmbientalRequest(

        @NotBlank(message = "Informe a rodada de onde vem a camada medida.")
        @Size(max = 40)
        String rodadaInsumo,

        @NotBlank(message = "Informe o nome da camada medida.")
        @Size(max = 120)
        String camadaInsumo,

        // Nulo vira "Area_do_Imovel", que e como o SICAR batiza o
        // perimetro em todo pacote do CAR.
        @Size(max = 120)
        String camadaImovel,

        @NotBlank(message = "Informe a competencia, no formato AAAA-MM.")
        @Size(max = 7)
        String competencia,

        // Filtro de tema sobre a camada medida. O ICV usa para separar a
        // vegetacao nativa do resto da cobertura (padrao REMANESCENTE);
        // o IAPP usa para separar a APP total das parcelas por tipo de
        // curso d'agua (padrao APP TOTAL). Os outros ignoram.
        @Size(max = 120)
        String filtroTema,

        // So o IAPP usa. Ele e o unico indicador que cruza TRES camadas:
        // imovel, APP e vegetacao. Nulos caem no padrao do CAR, e a
        // rodada da vegetacao cai na mesma da APP -- que e o caso real,
        // porque as duas vem do mesmo pacote.
        @Size(max = 40)
        String rodadaVegetacao,

        @Size(max = 120)
        String camadaVegetacao,

        @Size(max = 120)
        String filtroVegetacao,

        // So o IFC usa. Nulos significam "sem recorte de periodo".
        LocalDate de,
        LocalDate ate) {

    public String camadaImovelOuPadrao() {
        return vazio(camadaImovel) ? "Area_do_Imovel" : camadaImovel;
    }

    public String rodadaVegetacaoOuPadrao() {
        return vazio(rodadaVegetacao) ? rodadaInsumo : rodadaVegetacao;
    }

    public String camadaVegetacaoOuPadrao() {
        return vazio(camadaVegetacao) ? "Cobertura_do_Solo" : camadaVegetacao;
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }
}