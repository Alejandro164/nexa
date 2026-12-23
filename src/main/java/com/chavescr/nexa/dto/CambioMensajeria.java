package com.chavescr.nexa.dto;

/** Aviso interno sin texto, archivos ni datos personales. Se publica después de confirmar la transacción. */
public record CambioMensajeria(Tipo tipo, Long conversacion, Long actor, Long otro, Long mensaje) {
    public enum Tipo { MENSAJE, REACCION, LECTURA }
}
