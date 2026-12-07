package com.chavescr.nexa.dto;

import java.util.List;

/**
 * Todo lo que la pantalla de permisos del Chat de Inicio necesita: las columnas (roles), las filas
 * (herramientas con su permiso por rol) y los grupos en el orden en que se pintan las secciones.
 */
public record VistaPermisosAsistente(List<RolPermisoAsistente> roles, List<FilaPermisoAsistente> filas,
        List<String> grupos) {

    /** Una columna de la matriz: el rol y su nombre legible. */
    public record RolPermisoAsistente(String rol, String etiqueta) {
    }
}
