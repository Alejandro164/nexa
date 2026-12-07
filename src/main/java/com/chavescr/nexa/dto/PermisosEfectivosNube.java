package com.chavescr.nexa.dto;

/**
 * Permisos efectivos de un usuario o rol sobre Nube Nexa dentro de una dirección.
 * {@code ver} es la base: cualquier permiso adicional la implica; sin {@code ver}, todos quedan apagados.
 */
public record PermisosEfectivosNube(
        boolean ver,
        boolean verTodos,
        boolean subir,
        boolean modificar,
        boolean eliminar,
        boolean compartir) {

    public static PermisosEfectivosNube ninguno() {
        return new PermisosEfectivosNube(false, false, false, false, false, false);
    }

    public static PermisosEfectivosNube todos() {
        return new PermisosEfectivosNube(true, true, true, true, true, true);
    }

    /**
     * Normaliza dependencias: cualquier permiso adicional activa {@code ver};
     * si ningún permiso está activo, devuelve {@link #ninguno()}.
     */
    public PermisosEfectivosNube normalizar() {
        boolean extra = verTodos || subir || modificar || eliminar || compartir;
        if (!ver && !extra) {
            return ninguno();
        }
        return new PermisosEfectivosNube(true, verTodos, subir, modificar, eliminar, compartir);
    }

    /** Unión lógica para usuarios con múltiples roles. */
    public PermisosEfectivosNube unir(PermisosEfectivosNube otro) {
        if (otro == null) {
            return this;
        }
        return new PermisosEfectivosNube(
                ver || otro.ver,
                verTodos || otro.verTodos,
                subir || otro.subir,
                modificar || otro.modificar,
                eliminar || otro.eliminar,
                compartir || otro.compartir).normalizar();
    }
}
