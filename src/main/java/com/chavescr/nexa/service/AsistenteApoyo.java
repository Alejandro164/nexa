package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** Esquema, argumentos y JSON compartidos por las consultas del chat. No consulta datos escolares. */
public final class AsistenteApoyo {

    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private AsistenteApoyo() {
    }

    public static HerramientaAsistente lectura(String nombre, String descripcion, Map<String, Object> propiedades,
            List<String> requeridos, Predicate<ContextoAsistente> disponible,
            BiFunction<Map<String, Object>, ContextoAsistente, Object> ejecutar) {
        Map<String, Object> definicion = definicion(nombre, descripcion, propiedades, requeridos);
        return new HerramientaAsistente() {
            @Override
            public String nombre() {
                return nombre;
            }

            @Override
            public Efecto efecto() {
                return Efecto.LECTURA;
            }

            @Override
            public Map<String, Object> definicion() {
                return definicion;
            }

            @Override
            public boolean disponiblePara(ContextoAsistente ctx) {
                return disponible.test(ctx);
            }

            @Override
            public Object ejecutar(Map<String, Object> entrada, ContextoAsistente ctx) {
                if (!disponible.test(ctx)) {
                    throw new ErrorHerramienta("La herramienta " + nombre + " no está disponible.");
                }
                return ejecutar.apply(entrada == null ? Map.of() : entrada, ctx);
            }
        };
    }

    public static Map<String, Object> definicion(String nombre, String descripcion, Map<String, Object> propiedades,
            List<String> requeridos) {
        Map<String, Object> parametros = new LinkedHashMap<>();
        parametros.put("type", "object");
        parametros.put("properties", ordenado(propiedades));
        parametros.put("required", requeridos);
        parametros.put("additionalProperties", false);
        Map<String, Object> funcion = new LinkedHashMap<>();
        funcion.put("name", nombre);
        funcion.put("description", descripcion);
        funcion.put("parameters", parametros);
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "function");
        tool.put("function", funcion);
        return tool;
    }

    public static Map<String, Object> prop(String type, String description) {
        Map<String, Object> propiedad = new LinkedHashMap<>();
        propiedad.put("type", type);
        propiedad.put("description", description);
        return propiedad;
    }

    public static Map<String, Object> mapa(Object... pares) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pares.length; i += 2) {
            mapa.put(String.valueOf(pares[i]), pares[i + 1]);
        }
        return mapa;
    }

    public static String json(Object valor) {
        try {
            return JSON.writeValueAsString(valor);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo convertir el resultado", e);
        }
    }

    public static String texto(Object valor) {
        if (valor == null) {
            return null;
        }
        String texto = valor.toString().trim();
        return texto.isEmpty() ? null : texto;
    }

    public static Long numero(Object valor) {
        if (valor == null) {
            return null;
        }
        if (valor instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.valueOf(valor.toString().trim());
        } catch (NumberFormatException e) {
            throw new ErrorHerramienta("Se esperaba un número y llegó \"" + valor + "\".");
        }
    }

    public static Integer entero(Object valor) {
        Long numero = numero(valor);
        return numero == null ? null : numero.intValue();
    }

    public static LocalDate fecha(Object valor) {
        String texto = texto(valor);
        if (texto == null) {
            return null;
        }
        try {
            return LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            throw new ErrorHerramienta("La fecha \"" + texto + "\" debe tener el formato AAAA-MM-DD.");
        }
    }

    public static String normalizar(String texto) {
        return java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    public static String seccionDe(NivelAcademico nivel) {
        return nivel.getGrado() + "-" + nivel.getSeccion();
    }

    public static NivelAcademico nivelPorSeccion(List<NivelAcademico> niveles, String seccion) {
        String buscada = seccion.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        return niveles.stream()
                .filter(nivel -> seccionDe(nivel).toUpperCase(Locale.ROOT).equals(buscada)
                        || (nivel.getNombreCompleto() != null && nivel.getNombreCompleto().replaceAll("\\s+", "")
                                .toUpperCase(Locale.ROOT).equals(buscada)))
                .findFirst()
                .orElseThrow(() -> new ErrorHerramienta(
                        "No existe la sección " + seccion + " entre las que puedes ver. Usa el formato grado-sección, por ejemplo 8-2."));
    }

    public static Materia materiaPorNombre(List<Materia> materias, String nombre) {
        String buscada = normalizar(nombre);
        return materias.stream()
                .filter(materia -> materia.getNombre() != null && normalizar(materia.getNombre()).equals(buscada))
                .findFirst()
                .orElseThrow(() -> new ErrorHerramienta(
                        "No existe la materia " + nombre + " entre las que puedes ver."));
    }

    public static Long docenteSiNoEsDireccion(ContextoAsistente ctx) {
        return ctx.esGestionEscolar() ? null : ctx.usuarioId();
    }

    @SuppressWarnings("unchecked")
    private static Object ordenado(Object valor) {
        if (valor instanceof Map<?, ?> mapa) {
            Map<String, Object> ordenado = new TreeMap<>();
            mapa.forEach((clave, item) -> ordenado.put(String.valueOf(clave), ordenado(item)));
            return ordenado;
        }
        return valor;
    }
}
