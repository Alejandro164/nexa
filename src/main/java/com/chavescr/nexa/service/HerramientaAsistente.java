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

    boolean disponiblePara(ContextoAsistente ctx);

    Object ejecutar(Map<String, Object> entrada, ContextoAsistente ctx);
}
