package br.com.fatec.georural.dto.esquema;

// Os tipos que o tip_esquema sabe declarar.
//
// NUMERO_EM_TEXTO nao e redundancia: o CNUC declara ha_total como campo
// de TEXTO no DBF e guarda numero dentro. Validar como numero sem
// aceitar que a coluna e texto reprovaria a fonte inteira; validar como
// texto deixaria passar "abc" no lugar da area.
public enum TipoDeCampo {
    TEXTO,
    NUMERO,
    NUMERO_EM_TEXTO,
    DATA,
    DATA_HORA,
    LOGICO
}
