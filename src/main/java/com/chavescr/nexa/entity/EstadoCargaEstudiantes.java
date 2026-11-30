package com.chavescr.nexa.entity;

public enum EstadoCargaEstudiantes {
    APLICADA("Aplicada"),
    PARCIAL("Deshecha en parte"),
    DESHECHA("Deshecha");

    private final String etiqueta;

    EstadoCargaEstudiantes(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String getEtiqueta() {
        return etiqueta;
    }
}
