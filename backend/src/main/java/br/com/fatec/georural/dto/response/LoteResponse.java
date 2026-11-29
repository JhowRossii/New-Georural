package br.com.fatec.georural.dto.response;

import java.util.List;

// US#34.04. O resumo existe pelo mesmo motivo do resumo do envio: sem
// ele quem chamou tem que somar na mao para saber se o lote prestou.
public record LoteResponse(
        int pedidos,
        int concluidos,
        int parciais,
        int falhados,
        long duracaoSegundos,
        List<ItemDoLote> itens) {
}