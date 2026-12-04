package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.web.util.HtmlUtils;

/**
 * Formateo seguro de respuestas del asistente (negritas, listas reales, párrafos y enlaces HTMX a módulos
 * permitidos para el rol real del usuario). Escapa todo HTML antes de aplicar formato, evitando cualquier XSS.
 */
public final class AsistenteFormato {

    private static final Pattern ENLACE = Pattern.compile("\\[([^\\]\\n]{1,80})\\]\\((/[a-z0-9\\-/]{1,60})\\)");
    private static final Pattern NEGRITA = Pattern.compile("\\*\\*([^*\\n]{1,200})\\*\\*");

    private record ModuloRuta(String ruta, String nombre, Set<String> roles) {
        boolean permitidoPara(Set<String> rolesUsuario) {
            if (rolesUsuario == null || rolesUsuario.isEmpty()) {
                return false;
            }
            for (String rol : roles) {
                if (rolesUsuario.contains(rol)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final String ADMIN = "ROLE_ADMIN";
    private static final String DIRECTOR = "ROLE_DIRECTOR";
    private static final String DOCENTE = "ROLE_DOCENTE";
    private static final String PADRE = "ROLE_PADRE";
    private static final String ESTUDIANTE = "ROLE_ESTUDIANTE";
    private static final String SYSTEM = "ROLE_SYSTEM_CONFIG";

    private static final List<ModuloRuta> MODULOS = List.of(
            new ModuloRuta("/gestion-academica", "Gestión Académica", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/notas", "Notas", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/conducta", "Conducta", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/estudiantes", "Estudiantes", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/docentes", "Docentes", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/personal", "Acción de Personal", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/contacto", "Contacto", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/control-de-acceso", "Control de Acceso", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/horario", "Horario", Set.of(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)),
            new ModuloRuta("/agenda", "Agenda", Set.of(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)),
            new ModuloRuta("/classroom", "Classroom", Set.of(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)),
            new ModuloRuta("/entregas-academicas", "Entregas Académicas", Set.of(ADMIN, DIRECTOR, DOCENTE)),
            new ModuloRuta("/comunicacion", "Comunicación", Set.of(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)),
            new ModuloRuta("/oficios", "Documentos Oficiales", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/nube-nexa", "Nube Nexa", Set.of(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)),
            new ModuloRuta("/rendimiento-academico", "Rendimiento Académico", Set.of(ADMIN, ESTUDIANTE, PADRE)),
            new ModuloRuta("/configuracion-academica", "Configuración Académica", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/configuracion-institucional", "Configuración Institucional", Set.of(ADMIN, DIRECTOR)),
            new ModuloRuta("/configuracion", "Configuración", Set.of(SYSTEM)),
            new ModuloRuta("/usuarios", "Usuarios", Set.of(SYSTEM)),
            new ModuloRuta("/seguridad", "Seguridad", Set.of(SYSTEM)),
            new ModuloRuta("/direcciones", "Instituciones", Set.of(SYSTEM)));

    private AsistenteFormato() {
    }

    /** Mapa ruta -> nombre de los módulos permitidos para los roles reales del usuario. */
    public static Map<String, String> rutasPermitidas(Set<String> roles) {
        Map<String, String> permitidas = new LinkedHashMap<>();
        for (ModuloRuta m : MODULOS) {
            if (m.permitidoPara(roles)) {
                permitidas.put(m.ruta(), m.nombre());
            }
        }
        return permitidas;
    }

    /** Lista legible de rutas permitidas para incluir en el contexto del modelo. */
    public static String resumenRutasParaModelo(Set<String> roles) {
        Map<String, String> permitidas = rutasPermitidas(roles);
        if (permitidas.isEmpty()) {
            return "";
        }
        List<String> items = new ArrayList<>();
        permitidas.forEach((ruta, nombre) -> items.add("[" + nombre + "](" + ruta + ")"));
        return String.join(", ", items);
    }

    /**
     * Convierte texto con formato mínimo (**negritas**, listas "- " y enlaces [Texto](/ruta) validados)
     * a HTML seguro listo para pintar con {@code th:utext}.
     */
    public static String renderizarHtml(String texto, Set<String> roles) {
        if (texto == null || texto.isBlank()) {
            return "";
        }
        Set<String> permitidas = rutasPermitidas(roles).keySet();
        String normalizado = texto.replace("\r\n", "\n").replace('\r', '\n');
        String[] lineas = normalizado.split("\n", -1);

        StringBuilder html = new StringBuilder();
        List<String> parrafoActual = new ArrayList<>();
        List<String> listaActual = new ArrayList<>();

        for (String linea : lineas) {
            String recortada = linea.trim();
            if (recortada.isEmpty()) {
                vaciarParrafo(html, parrafoActual, permitidas);
                vaciarLista(html, listaActual, permitidas);
                continue;
            }
            if (recortada.startsWith("- ") || recortada.startsWith("• ")) {
                vaciarParrafo(html, parrafoActual, permitidas);
                listaActual.add(recortada.substring(2).trim());
            } else {
                vaciarLista(html, listaActual, permitidas);
                parrafoActual.add(recortada);
            }
        }
        vaciarParrafo(html, parrafoActual, permitidas);
        vaciarLista(html, listaActual, permitidas);
        return html.toString();
    }

    private static void vaciarParrafo(StringBuilder html, List<String> lineas, Set<String> permitidas) {
        if (lineas.isEmpty()) {
            return;
        }
        html.append("<p>");
        for (int i = 0; i < lineas.size(); i++) {
            if (i > 0) {
                html.append("<br>");
            }
            html.append(formatearInline(lineas.get(i), permitidas));
        }
        html.append("</p>");
        lineas.clear();
    }

    private static void vaciarLista(StringBuilder html, List<String> items, Set<String> permitidas) {
        if (items.isEmpty()) {
            return;
        }
        html.append("<ul>");
        for (String item : items) {
            html.append("<li>").append(formatearInline(item, permitidas)).append("</li>");
        }
        html.append("</ul>");
        items.clear();
    }

    private static String formatearInline(String texto, Set<String> permitidas) {
        // Primero detectamos enlaces en el texto original, escapando cada segmento por separado.
        Matcher matcher = ENLACE.matcher(texto);
        StringBuilder out = new StringBuilder();
        int ultimo = 0;
        while (matcher.find()) {
            out.append(escaparYNegritas(texto.substring(ultimo, matcher.start())));
            String etiqueta = matcher.group(1).trim();
            String ruta = matcher.group(2).trim();
            if (permitidas.contains(ruta)) {
                String rutaEsc = HtmlUtils.htmlEscape(ruta);
                String etiqEsc = escaparYNegritas(etiqueta);
                out.append("<a class=\"chat-enlace\" href=\"").append(rutaEsc)
                        .append("\" hx-get=\"").append(rutaEsc)
                        .append("\" hx-target=\".content-area\" hx-swap=\"innerHTML\" hx-push-url=\"true\">")
                        .append(etiqEsc)
                        .append("</a>");
            } else {
                out.append(escaparYNegritas(etiqueta));
            }
            ultimo = matcher.end();
        }
        out.append(escaparYNegritas(texto.substring(ultimo)));
        return out.toString();
    }

    private static String escaparYNegritas(String segmento) {
        if (segmento == null || segmento.isEmpty()) {
            return "";
        }
        String escapado = HtmlUtils.htmlEscape(segmento);
        Matcher m = NEGRITA.matcher(escapado);
        StringBuilder sb = new StringBuilder();
        int ultimo = 0;
        while (m.find()) {
            sb.append(escapado, ultimo, m.start());
            sb.append("<strong>").append(m.group(1)).append("</strong>");
            ultimo = m.end();
        }
        sb.append(escapado, ultimo, escapado.length());
        return sb.toString();
    }
}
