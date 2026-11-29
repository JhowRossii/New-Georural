package br.com.fatec.georural.entity;

// As quatro zonas do data lake. O nome do bucket de cada uma vem da
// configuracao, nao do codigo: trocar de tenancy nao recompila nada.
public enum Zona {
    BRUTA,
    QUARENTENA,
    TRATADA,
    PUBLICADA
}
