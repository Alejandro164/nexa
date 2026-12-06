package com.chavescr.nexa.dto;

import java.util.Map;

/**
 * Una fila de la matriz de permisos del Chat de Inicio que pinta Configuración: la herramienta,
 * su grupo y si cada rol la tiene permitida. La clave del mapa es el nombre del rol
 * ({@code ROLE_ADMIN}, …) y el mapa conserva el orden de columnas de la pantalla.
 */
public record FilaPermisoAsistente(String herramienta, String etiqueta, String grupo, boolean sensible,
        Map<String, Boolean> porRol) {
}
