package com.chavescr.nexa.dto;

public record EstudianteFamiliar(Long encargadoId, Long id, String nombre, String cedula,
                                  String usuario, Integer grado, String seccion, boolean activo) {
    public String detalle() {
        String identificador = cedula == null || cedula.isBlank() ? "@" + usuario : cedula;
        String nivel = grado == null ? "" : " · " + grado + " - " + seccion;
        return identificador + nivel + (activo ? "" : " · Inactivo");
    }
}
