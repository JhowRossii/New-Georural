package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.Zona;
import java.io.InputStream;
import java.nio.file.Path;

// O que o resto do sistema sabe sobre o data lake. Nenhuma classe da
// SDK da OCI aparece aqui: quem usa isto nao precisa saber em que nuvem
// o arquivo esta.
public interface ArmazenamentoDeObjetos {

    // Recebe um caminho em disco, nao bytes. Arquivo de 2 GB nao cabe na
    // memoria, e o multipart precisa reler pedacos para repetir os que
    // falharem.
    void guardar(Zona zona, String chave, Path arquivo, String tipoDeConteudo);

    // Quem chama fecha. O retorno e um fluxo da rede, nao um buffer --
    // deixar aberto prende a conexao no pool do Apache ate travar.
    InputStream abrir(Zona zona, String chave);

    // Nao existe remover, de proposito. O dado guardado e a prova de
    // que o calculo usou o que foi recebido, e a politica da conta no
    // OCI nega remocao -- as duas coisas dizem a mesma coisa.
}
