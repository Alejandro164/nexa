package com.chavescr.nexa.dto;

import java.util.Map;

/**
 * Una fila de la matriz de permisos del Chat de Inicio que pinta Configuración: la herramienta,
 * su grupo, si cada rol la tiene permitida y si ese rol es elegible según el techo de seguridad.
 * La clave de los mapas es el nombre del rol ({@code ROLE_ADMIN}, …) en el orden de columnas.
 */
public record FilaPermisoAsistente(String herramienta, String etiqueta, String grupo, boolean sensible,
        Map<String, Boolean> porRol, Map<String, Boolean> elegiblePorRol) {
}
