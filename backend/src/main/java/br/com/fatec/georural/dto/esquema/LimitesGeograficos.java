package br.com.fatec.georural.dto.esquema;

// A caixa dentro da qual uma coordenada brasileira tem que cair.
//
// Serve para duas coisas: reprovar o que esta fora, e -- mais util --
// descobrir POR QUE esta fora. Trocar latitude por longitude, ou
// inverter o sinal, e testar de novo e o que transforma "coordenada
// invalida" em "latitude e longitude parecem trocadas".
public record LimitesGeograficos(
        double lonMin, double lonMax,
        double latMin, double latMax) {

    public boolean contem(double longitude, double latitude) {
        return longitude >= lonMin && longitude <= lonMax
                && latitude >= latMin && latitude <= latMax;
    }
}
