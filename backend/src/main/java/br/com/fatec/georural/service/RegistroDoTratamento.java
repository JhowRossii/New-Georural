package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.MovimentacaoZona;
import br.com.fatec.georural.entity.Usuario;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.MovimentacaoZonaRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// O evento de chegada a zona tratada (parte da US#33). Separado da
// etapa pelo mesmo motivo da quarentena: a etapa roda fora de
// transacao, porque ler e gravar milhares de feicoes leva minutos e
// nenhuma conexao do Oracle pode ficar presa durante isso.
@Service
public class RegistroDoTratamento {

    private final ArquivoBrutoRepository arquivos;
    private final UsuarioRepository usuarios;
    private final MovimentacaoZonaRepository movimentacoes;

    public RegistroDoTratamento(ArquivoBrutoRepository arquivos, UsuarioRepository usuarios,
                                MovimentacaoZonaRepository movimentacoes) {
        this.arquivos = arquivos;
        this.usuarios = usuarios;
        this.movimentacoes = movimentacoes;
    }

    @Transactional
    public void chegouNaTratada(Long arquivoId, Long usuarioId, int feicoes, int camadas) {
        ArquivoBruto arquivo = arquivos.getReferenceById(arquivoId);
        Usuario responsavel = usuarios.getReferenceById(usuarioId);
        movimentacoes.save(new MovimentacaoZona(arquivo, responsavel, Zona.TRATADA,
                feicoes + " feicao(oes) em " + camadas + " camada(s) gravadas na zona tratada."));
    }
}