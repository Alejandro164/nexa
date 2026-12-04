package com.chavescr.nexa.dto;

import java.io.Serializable;

/**
 * Hora de inicio de la consulta que está corriendo en esta sesión. Si pasaron 90 segundos se considera libre,
 * para que una caída no deje el chat bloqueado. En un nodo, el mutex de la sesión ya serializa los POST.
 */
public final class ConsultaEnCursoAsistente implements Serializable {

    private static final long serialVersionUID = 1L;

    private long inicioEpochMs;

    public boolean ocupada(long ahora, long plazoMs) {
        return inicioEpochMs > 0 && ahora - inicioEpochMs < plazoMs;
    }

    public void iniciar(long ahora) {
        inicioEpochMs = ahora;
    }

    public void liberar() {
        inicioEpochMs = 0;
    }
}
