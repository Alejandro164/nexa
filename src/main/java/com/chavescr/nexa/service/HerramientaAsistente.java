package com.chavescr.nexa.service;

import java.util.Map;

import com.chavescr.nexa.dto.ContextoAsistente;

/**
 * Una consulta que el chat puede ofrecer. El efecto distingue la lectura de esta versión de una escritura futura.
 */
public interface HerramientaAsistente {

    enum Efecto { LECTURA, ESCRITURA }

    String nombre();

    Efecto efecto();

    /** Definición en el formato de Chat Completions, siempre con las mismas claves. */
    Map<String, Object> definicion();

    /**
     * Permiso por defecto según el rol: a quién se le ofrecía esta consulta antes de que los
     * permisos fueran configurables. No es el control que se aplica en producción: el permiso
     * efectivo lo resuelve {@link AsistentePermisoService} (lo guardado en la matriz manda sobre
     * este valor) y lo hace cumplir {@link AsistenteRegistro} al ofrecer y al ejecutar.
     */
    boolean disponiblePara(ContextoAsistente ctx);

    Object ejecutar(Map<String, Object> entrada, ContextoAsistente ctx);
}
