package br.com.fatec.georural.dto.response;

// US#15: "conferir a qualidade de uma execucao e, se ela estiver
// aprovada, publicar". O veredito vem em lingua de gente para ir
// direto para a tela.
public record QualidadeResponse(Long versaoId, boolean aprovada, String veredito) {
}