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
                // Sin control de permiso aquí: la autorización vive solo en AsistenteRegistro, que
                // la comprueba al ofrecer la herramienta y otra vez antes de ejecutar. Repetir el
                // predicado por defecto en este punto impediría que la matriz configurable ampliara
                // un acceso que System Config otorgó a propósito.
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
        String buscada = normalizarSeccion(seccion);
        return niveles.stream()
                .filter(nivel -> normalizarSeccion(seccionDe(nivel)).equals(buscada)
                        || (nivel.getNombreCompleto() != null
                                && normalizarSeccion(nivel.getNombreCompleto()).equals(buscada)))
                .findFirst()
                .orElseThrow(() -> {
                    int limite = 60;
                    String disponibles = niveles.stream()
                            .limit(limite)
                            .map(AsistenteApoyo::seccionDe)
                            .reduce((a, b) -> a + ", " + b)
                            .orElse("");
                    String resto = niveles.size() > limite ? " (y " + (niveles.size() - limite) + " más)" : "";
                    String detalle = disponibles.isEmpty()
                            ? "Usa el formato grado-sección, por ejemplo 8-2."
                            : "Secciones disponibles (" + niveles.size() + " en total): " + disponibles + resto + ".";
                    return new ErrorHerramienta(
                            "No existe la sección \"" + seccion + "\". " + detalle);
                });
    }

    private static String normalizarSeccion(String texto) {
        if (texto == null) {
            return "";
        }
        return normalizar(texto)
                .replaceAll("[°º]", "-")
                .replaceAll("\\s*-\\s*", "-")
                .replaceAll("\\s+", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "")
                .toUpperCase(Locale.ROOT);
    }

    public static Materia materiaPorNombre(List<Materia> materias, String nombre) {
        String buscada = normalizar(nombre);
        List<Materia> exactas = materias.stream()
                .filter(materia -> materia.getNombre() != null && normalizar(materia.getNombre()).equals(buscada))
                .toList();
        if (!exactas.isEmpty()) {
            return exactas.get(0);
        }
        List<Materia> parciales = materias.stream()
                .filter(materia -> materia.getNombre() != null
                        && (normalizar(materia.getNombre()).contains(buscada)
                                || buscada.contains(normalizar(materia.getNombre()))))
                .toList();
        if (parciales.size() == 1) {
            return parciales.get(0);
        }
        if (parciales.size() > 1) {
            String opciones = parciales.stream().map(Materia::getNombre).reduce((a, b) -> a + ", " + b).orElse("");
            throw new ErrorHerramienta(
                    "Hay varias materias que coinciden con \"" + nombre + "\": " + opciones + ". Indica cuál.");
        }
        String disponibles = materias.stream()
                .limit(20)
                .map(Materia::getNombre)
                .filter(n -> n != null && !n.isBlank())
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
        String detalle = disponibles.isEmpty() ? "" : " Materias disponibles: " + disponibles + ".";
        throw new ErrorHerramienta(
                "No existe la materia " + nombre + " entre las que puedes ver." + detalle);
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
