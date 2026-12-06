package com.chavescr.nexa.dto;

/** Fila de la matriz de permisos de Nube Nexa por rol en Configuración Institucional. */
public record FilaPermisoRolNube(
        String rol,
        String etiqueta,
        String descripcion,
        boolean ver,
        boolean verTodos,
        boolean subir,
        boolean modificar,
        boolean eliminar,
        boolean compartir,
        boolean protegerVer) {
}
