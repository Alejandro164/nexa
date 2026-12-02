package com.chavescr.nexa.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** Llamadas al modelo en la ventana de cupo. Vive en la sesión, por eso es Serializable. */
public final class CupoAsistente implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<Long> marcas = new ArrayList<>();

    public boolean admite(long ahora, long ventanaMs, int maximo) {
        depurar(ahora, ventanaMs);
        return marcas.size() < maximo;
    }

    public void anotar(long ahora) {
        marcas.add(ahora);
    }

    public int tamanio(long ahora, long ventanaMs) {
        depurar(ahora, ventanaMs);
        return marcas.size();
    }

    private void depurar(long ahora, long ventanaMs) {
        marcas.removeIf(marca -> ahora - marca > ventanaMs);
    }
}
