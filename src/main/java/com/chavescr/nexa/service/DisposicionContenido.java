package com.chavescr.nexa.service;

/**
 * Arma {@code Content-Disposition} sin comillas ni saltos de línea en el nombre visible.
 */
public final class DisposicionContenido {

    private DisposicionContenido() {
    }

    public static String inline(String nombre) {
        return "inline; filename=\"" + limpiar(nombre) + "\"";
    }

    public static String adjunto(String nombre) {
        return "attachment; filename=\"" + limpiar(nombre) + "\"";
    }

    public static String limpiar(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return "archivo";
        }
        return nombre.replace("\"", "").replace("\r", "").replace("\n", "");
    }
}
