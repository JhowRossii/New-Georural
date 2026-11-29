package br.com.fatec.georural.service;

import java.io.InputStream;

// Um arquivo chegando, sem nada de web. O controller traduz o que o
// Spring entregou para isto, e o servico nao conhece MultipartFile.
public record ArquivoEnviado(String nome, String tipoConteudo, long tamanho, InputStream conteudo) {
}
