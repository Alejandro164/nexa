package com.chavescr.nexa.service;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Catálogo estático de provincia, cantón y distrito. Misma fuente que el formulario de matrícula. */
final class UbicacionesCostaRica {

    private final Map<String, Provincia> provincias = new LinkedHashMap<>();

    private UbicacionesCostaRica(JsonNode raiz) {
        for (JsonNode nodo : raiz.path("provincias")) {
            Provincia provincia = new Provincia(nodo.path("nombre").asText());
            for (JsonNode canton : nodo.path("cantones")) {
                Canton dato = new Canton(canton.path("nombre").asText());
                for (JsonNode distrito : canton.path("distritos")) {
                    dato.distritos.put(clave(distrito.asText()), distrito.asText());
                }
                provincia.cantones.put(clave(dato.nombre), dato);
            }
            provincias.put(clave(provincia.nombre), provincia);
        }
    }

    static UbicacionesCostaRica cargar() throws IOException {
        try (InputStream in = UbicacionesCostaRica.class.getResourceAsStream("/static/data/cr-ubicaciones.json")) {
            if (in == null) {
                throw new IOException("No está el catálogo de ubicaciones.");
            }
            return new UbicacionesCostaRica(new ObjectMapper().readTree(in));
        }
    }

    String provincia(String texto) {
        Provincia provincia = provincias.get(clave(texto));
        return provincia == null ? null : provincia.nombre;
    }

    String canton(String provincia, String texto) {
        Provincia dato = provincias.get(clave(provincia));
        if (dato == null) {
            return null;
        }
        Canton canton = dato.cantones.get(clave(texto));
        return canton == null ? null : canton.nombre;
    }

    String distrito(String provincia, String canton, String texto) {
        Provincia datoProvincia = provincias.get(clave(provincia));
        if (datoProvincia == null) {
            return null;
        }
        Canton datoCanton = datoProvincia.cantones.get(clave(canton));
        if (datoCanton == null) {
            return null;
        }
        return datoCanton.distritos.get(clave(texto));
    }

    private static String clave(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static final class Provincia {
        private final String nombre;
        private final Map<String, Canton> cantones = new LinkedHashMap<>();

        private Provincia(String nombre) {
            this.nombre = nombre;
        }
    }

    private static final class Canton {
        private final String nombre;
        private final Map<String, String> distritos = new LinkedHashMap<>();

        private Canton(String nombre) {
            this.nombre = nombre;
        }
    }
}
