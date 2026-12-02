package com.chavescr.nexa.entity;

/**
 * Las 27 Direcciones Regionales de Educación oficiales del Ministerio de Educación Pública (MEP) de Costa Rica,
 * ordenadas alfabéticamente por nombre para facilitar su selección en formularios.
 */
public enum DireccionRegional {
    AGUIRRE("Aguirre"),
    ALAJUELA("Alajuela"),
    CANAS("Cañas"),
    CARTAGO("Cartago"),
    COTO("Coto"),
    DESAMPARADOS("Desamparados"),
    GRANDE_DE_TERRABA("Grande de Térraba"),
    GUAPILES("Guápiles"),
    HEREDIA("Heredia"),
    LIBERIA("Liberia"),
    LIMON("Limón"),
    LOS_SANTOS("Los Santos"),
    NICOYA("Nicoya"),
    OCCIDENTE("Occidente"),
    PENINSULAR("Peninsular"),
    PEREZ_ZELEDON("Pérez Zeledón"),
    PUNTARENAS("Puntarenas"),
    PURISCAL("Puriscal"),
    SAN_CARLOS("San Carlos"),
    SAN_JOSE_CENTRAL("San José Central"),
    SAN_JOSE_NORTE("San José Norte"),
    SAN_JOSE_OESTE("San José Oeste"),
    SANTA_CRUZ("Santa Cruz"),
    SARAPIQUI("Sarapiquí"),
    SULA("Sulá"),
    TURRIALBA("Turrialba"),
    ZONA_NORTE_NORTE("Zona Norte - Norte");

    private final String etiqueta;

    DireccionRegional(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String getEtiqueta() {
        return etiqueta;
    }

    public static DireccionRegional desdeNombre(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return DireccionRegional.valueOf(valor.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("La dirección regional seleccionada no es válida.");
        }
    }
}
