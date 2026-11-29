package br.com.fatec.georural.dto.response;

// O que saiu de uma camada no tratamento. areaDissolvidaHa menor que
// areaHa significa sobreposicao entre as feicoes -- e a diferenca E a
// sobreposicao, que e o numero que o indicador precisa.
public record CamadaTratada(
        String camada,
        int feicoes,
        Double areaHa,
        int recortadas,
        Double areaDissolvidaHa) {
}