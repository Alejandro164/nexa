package com.chavescr.nexa.dto;

import java.util.Locale;

/** Espacio de la Nube de una dirección. El cupo por defecto es un bloque de 50 GB. */
public final class CupoNube {

    public static final long LIMITE_BYTES = 50L * 1024 * 1024 * 1024;

    private final long usado;
    private final long limite;

    public CupoNube(long usado, long limite) {
        this.usado = Math.max(0, usado);
        this.limite = limite;
    }

    public long getUsado() {
        return usado;
    }

    public long getLimite() {
        return limite;
    }

    public long getDisponible() {
        return Math.max(0, limite - usado);
    }

    public int getPorcentaje() {
        if (limite <= 0) {
            return 100;
        }
        return (int) Math.min(100, Math.round(usado * 100.0 / limite));
    }

    public String getEtiqueta() {
        return texto(usado) + " de " + texto(limite);
    }

    public String mensajeSinEspacio() {
        long quedan = getDisponible();
        if (quedan <= 0) {
            return "No hay espacio disponible. El cupo de 50 GB está lleno.";
        }
        return "No hay espacio suficiente. Quedan " + texto(quedan) + " de 50 GB.";
    }

    public static String texto(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double valor = bytes;
        String[] unidades = { "KB", "MB", "GB" };
        int indice = -1;
        while (valor >= 1024 && indice < unidades.length - 1) {
            valor /= 1024;
            indice++;
        }
        String numero = valor >= 10 || valor == Math.rint(valor)
                ? String.valueOf(Math.round(valor))
                : String.format(Locale.US, "%.1f", valor);
        return numero + " " + unidades[indice];
    }
}
