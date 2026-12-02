package com.chavescr.nexa.service;

/**
 * Resultado de una herramienta que vuelve al modelo como texto de error. No se le muestra a la persona.
 */
public class ErrorHerramienta extends RuntimeException {

    public ErrorHerramienta(String mensaje) {
        super(mensaje);
    }
}
