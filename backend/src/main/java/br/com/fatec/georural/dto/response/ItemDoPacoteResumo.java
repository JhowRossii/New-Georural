package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.ItemDoPacote;

// Uma linha do conteudo de um pacote. Sem o arquivo: ele e o contexto
// da rota.
public record ItemDoPacoteResumo(
        String caminho,
        int nivel,
        String formato,
        Long tamanhoBytes) {

    public static ItemDoPacoteResumo de(ItemDoPacote item) {
        return new ItemDoPacoteResumo(
                item.getCaminho(), item.getNivel(), item.getFormato(), item.getTamanhoBytes());
    }
}
