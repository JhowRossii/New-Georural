package br.com.fatec.georural.service;

import br.com.fatec.georural.service.leitura.Numeros;
import br.com.fatec.georural.service.leitura.Amostra;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NumerosTest {
    @Test void distingueNumeroNativoDeTexto() {
        assertEquals(1.1, Numeros.lerNativo("1.100").valor(), 0.000001);
        assertFalse(Numeros.lerNativo("1.100").ambiguo());
        assertTrue(Numeros.ler("1.100", null).ambiguo());
        assertEquals(1100.0, Numeros.ler("1.100", Numeros.FORMATO_BRASILEIRO).valor(), 0.000001);
        assertNull(Numeros.lerNativo("ABC").valor());
        assertNull(Numeros.lerNativo("1,100").valor());
        assertNull(Numeros.lerNativo("1e999").valor());
        assertNull(Numeros.ler("NaN", null).valor());
    }
    @Test void distingueTiposPorLinhaGeoJson() {
        var a = new Amostra("teste", "GEOJSON", 4674, null, List.of("area"), Map.of(),
                List.of(Map.of("area", "1.100"), Map.of("area", "1.100")), 2, true, null,
                List.of(Set.of("area"), Set.of()));
        assertTrue(a.numeroNativo("AREA", 1));
        assertFalse(a.numeroNativo("area", 2));
    }
    @Test void reconheceCampoDbf() {
        var a = new Amostra("teste", "SHP", 4674, null, List.of("area"), Map.of("area", "NUMERO"),
                List.of(Map.of("area", "1.100")), 1, true, null);
        assertTrue(a.numeroNativo("AREA", 1));
    }
}
