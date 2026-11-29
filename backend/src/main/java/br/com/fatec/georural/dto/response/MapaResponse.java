package br.com.fatec.georural.dto.response;

import java.util.List;
import java.util.Map;

// US#05. FeatureCollection de GeoJSON, com duas regras que o front
// depende:
//
// 1. O imovel SEM resultado nao ganha a chave do indicador. Nao vem
//    "iae": null -- a chave simplesmente nao existe. Assim o front nao
//    precisa testar nulo em lugar nenhum para nao desenhar card vazio.
// 2. "indicadores" lista so os que aparecem em pelo menos um imovel
//    desta resposta. A legenda sai dali, nunca de um catalogo fixo,
//    entao e impossivel a legenda mostrar indicador que o mapa nao tem.
//
// Zero e diferente de ausente: imovel com IAE calculado em 0% TEM a
// chave, porque 0% de area embargada e informacao, nao falta dela.
public record MapaResponse(
        String type,
        List<String> indicadores,
        List<Feicao> features) {

    public record Feicao(String type, Map<String, Object> properties, Object geometry) {
    }

    public static MapaResponse de(List<String> indicadores, List<Feicao> feicoes) {
        return new MapaResponse("FeatureCollection", indicadores, feicoes);
    }
}