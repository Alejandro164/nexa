package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.PanelInicio;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Usuario;

/**
 * Personas que el usuario ya puede abrir. La dirección ve toda la dirección, el docente solo sus secciones
 * guía (el mismo corte de Notas), el padre solo a sus hijos y el estudiante solo a sí mismo. No se unen roles.
 */
@Service
public class AsistenteEstudiantesHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_ESTUDIANTES = 30;

    private final DashboardService dashboardService;
    private final DocenteGuiaService docenteGuiaService;
    private final ConfiguracionAcademicaService configuracionAcademicaService;

    public AsistenteEstudiantesHerramientas(DashboardService dashboardService, DocenteGuiaService docenteGuiaService,
            ConfiguracionAcademicaService configuracionAcademicaService) {
        this.dashboardService = dashboardService;
        this.docenteGuiaService = docenteGuiaService;
        this.configuracionAcademicaService = configuracionAcademicaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(buscar(), resumen());
    }

    private HerramientaAsistente buscar() {
        return AsistenteApoyo.lectura("buscar_estudiantes",
                "Busca estudiantes que el usuario puede consultar, por nombre, sección, materias especiales, "
                        + "apoyo curricular (adecuación) o beca. Devuelve id, nombre, sección, materias especiales, "
                        + "encargados registrados y (para personal) apoyo curricular y beca (máximo 30). "
                        + "Úsala para localizar al estudiante y obtener su id antes de llamar a resumen_de_estudiante.",
                Map.of(
                        "nombre", AsistenteApoyo.prop("string", "Parte del nombre o apellido."),
                        "grado", AsistenteApoyo.prop("integer", "Número de grado, por ejemplo 10 o 7."),
                        "seccion", AsistenteApoyo.prop("string", "Grado y sección exactos, por ejemplo 8-2 o 1-A."),
                        "solo_con_materias_especiales", AsistenteApoyo.prop("boolean",
                                "true para devolver solo estudiantes que tienen al menos una materia especial asignada."),
                        "materia_especial", AsistenteApoyo.prop("string",
                                "Filtra por el nombre de una materia especial asignada, por ejemplo Hogar o Contabilidad."),
                        "solo_con_apoyo_curricular", AsistenteApoyo.prop("boolean",
                                "true para devolver solo estudiantes con apoyo curricular / adecuación. Solo personal."),
                        "solo_becados", AsistenteApoyo.prop("boolean",
                                "true para devolver solo estudiantes becados. Solo personal.")),
                List.of(),
                this::puedeBuscar,
                (entrada, ctx) -> buscar(ctx,
                        AsistenteApoyo.texto(entrada.get("nombre")),
                        AsistenteApoyo.entero(entrada.get("grado")),
                        AsistenteApoyo.texto(entrada.get("seccion")),
                        esVerdadero(entrada.get("solo_con_materias_especiales")),
                        AsistenteApoyo.texto(entrada.get("materia_especial")),
                        esVerdadero(entrada.get("solo_con_apoyo_curricular")),
                        esVerdadero(entrada.get("solo_becados"))));
    }

    private HerramientaAsistente resumen() {
        return AsistenteApoyo.lectura("resumen_de_estudiante",
                "Ficha completa e información personal y académica de un estudiante: sección, notas del período, "
                        + "promedio, conducta, ausencias, tardías, llamadas, boletas, materias especiales asignadas, "
                        + "encargados/padres (con correo y teléfono para personal) y (para personal) fecha de nacimiento, "
                        + "género, nacionalidad, ubicación, correo, teléfono, apoyo curricular (adecuación), beca y plan nacional. "
                        + "Solo si esa persona ya puede abrir al estudiante.",
                Map.of("estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante.")),
                List.of("estudiante_id"),
                this::puedeBuscar,
                (entrada, ctx) -> {
                    Usuario estudiante = visible(ctx, AsistenteApoyo.numero(entrada.get("estudiante_id")));
                    List<String> especiales = materiasEspecialesDe(estudiante, ctx.direccionId());
                    List<PanelInicio.Estudiante> resumen = estudiante.getNivelAcademico() == null
                            ? List.of()
                            : dashboardService.resumenEstudiantes(ctx.direccionId(), List.of(estudiante));
                    Map<String, Object> fila = new LinkedHashMap<>();
                    if (resumen.isEmpty()) {
                        fila.put("nombre", estudiante.getNombre());
                        fila.put("seccion", estudiante.getNivelAcademico() == null
                                ? "Sin sección"
                                : AsistenteApoyo.seccionDe(estudiante.getNivelAcademico()));
                        fila.put("nota", "No hay calificaciones registradas del período para este estudiante.");
                    } else {
                        fila.put("estudiante", resumen.get(0));
                    }
                    fila.put("materias_especiales", especiales);
                    fila.put("encargados", ctx.esStaffEscolar()
                            ? encargadosConContactoDe(estudiante)
                            : encargadosNombresDe(estudiante));
                    if (ctx.esStaffEscolar()) {
                        fila.put("fecha_nacimiento", estudiante.getFechaNacimiento());
                        fila.put("genero", estudiante.getGenero());
                        fila.put("nacionalidad", estudiante.getNacionalidad());
                        String ubicacion = unirUbicacion(estudiante);
                        if (!ubicacion.isEmpty()) {
                            fila.put("ubicacion", ubicacion);
                        }
                        fila.put("email", estudiante.getEmail());
                        fila.put("telefono", estudiante.getTelefono());
                        fila.put("posee_apoyo_curricular", Boolean.TRUE.equals(estudiante.getPoseeApoyoCurricular()));
                        fila.put("becado", Boolean.TRUE.equals(estudiante.getBecado()));
                        fila.put("es_plan_nacional", Boolean.TRUE.equals(estudiante.getEsPlanNacional()));
                    }
                    if (ctx.esGestionEscolar()) {
                        fila.put("cedula", estudiante.getCedula());
                    }
                    return fila;
                });
    }

    private boolean puedeBuscar(ContextoAsistente ctx) {
        return ctx.esGestionEscolar() || ctx.esDocente() || ctx.esPadre() || ctx.esEstudiante();
    }

    private Map<String, Object> buscar(ContextoAsistente ctx, String nombre, Integer grado, String seccion,
            boolean soloConEspeciales, String materiaEspecialFiltro,
            boolean soloConApoyoCurricular, boolean soloBecados) {
        Long nivelId = null;
        if (seccion != null) {
            nivelId = AsistenteApoyo.nivelPorSeccion(
                    configuracionAcademicaService.listarNivelesActivos(ctx.direccionId()), seccion).getId();
        }
        String buscado = nombre == null ? null : AsistenteApoyo.normalizar(nombre);
        String[] tokens = buscado == null ? null : buscado.split("\\s+");
        String filtroEspecial = materiaEspecialFiltro == null ? null : AsistenteApoyo.normalizar(materiaEspecialFiltro);
        boolean puedeVerExpedienteStaff = ctx.esStaffEscolar();
        List<Map<String, Object>> encontrados = new ArrayList<>();
        int total = 0;
        for (Usuario estudiante : visibles(ctx).values()) {
            if (nivelId != null && (estudiante.getNivelAcademico() == null
                    || !nivelId.equals(estudiante.getNivelAcademico().getId()))) {
                continue;
            }
            if (grado != null && (estudiante.getNivelAcademico() == null
                    || !grado.equals(estudiante.getNivelAcademico().getGrado()))) {
                continue;
            }
            if (tokens != null && !coincideNombre(estudiante.getNombre(), tokens)) {
                continue;
            }
            List<String> especiales = materiasEspecialesDe(estudiante, ctx.direccionId());
            if (soloConEspeciales && especiales.isEmpty()) {
                continue;
            }
            if (filtroEspecial != null && especiales.stream()
                    .noneMatch(m -> AsistenteApoyo.normalizar(m).contains(filtroEspecial))) {
                continue;
            }
            if (puedeVerExpedienteStaff && soloConApoyoCurricular
                    && !Boolean.TRUE.equals(estudiante.getPoseeApoyoCurricular())) {
                continue;
            }
            if (puedeVerExpedienteStaff && soloBecados && !Boolean.TRUE.equals(estudiante.getBecado())) {
                continue;
            }
            total++;
            if (encontrados.size() < MAX_ESTUDIANTES) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("id", estudiante.getId());
                fila.put("nombre", estudiante.getNombre());
                fila.put("seccion", estudiante.getNivelAcademico() == null
                        ? "Sin sección"
                        : AsistenteApoyo.seccionDe(estudiante.getNivelAcademico()));
                fila.put("materias_especiales", especiales);
                fila.put("encargados", encargadosNombresDe(estudiante));
                if (puedeVerExpedienteStaff) {
                    fila.put("posee_apoyo_curricular", Boolean.TRUE.equals(estudiante.getPoseeApoyoCurricular()));
                    fila.put("becado", Boolean.TRUE.equals(estudiante.getBecado()));
                }
                encontrados.add(fila);
            }
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("total", total);
        respuesta.put("estudiantes", encontrados);
        if (!ctx.esGestionEscolar()) {
            if (ctx.esEstudiante() && !ctx.esDocente() && !ctx.esPadre()) {
                respuesta.put("alcance", "Con el rol de estudiante solo puedes consultar tu propia información; no se muestra la lista ni los datos de otros compañeros de la sección.");
            } else if (ctx.esPadre() && !ctx.esDocente()) {
                respuesta.put("alcance", "Con el rol de padre o encargado solo puedes consultar la información de tus hijos vinculados; no se muestran otros estudiantes.");
            } else if (ctx.esDocente()) {
                respuesta.put("alcance", "Con el rol de docente solo puedes consultar los estudiantes de tus secciones guía.");
            }
        }
        if (total > encontrados.size()) {
            respuesta.put("nota", "Hay más resultados; afina la búsqueda por nombre, sección o filtro.");
        }
        return respuesta;
    }

    private static List<String> encargadosNombresDe(Usuario estudiante) {
        if (estudiante == null || estudiante.getPadres() == null || estudiante.getPadres().isEmpty()) {
            return List.of();
        }
        return estudiante.getPadres().stream()
                .filter(p -> p != null && p.getNombre() != null && !p.getNombre().isBlank())
                .map(Usuario::getNombre)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private static List<Map<String, Object>> encargadosConContactoDe(Usuario estudiante) {
        if (estudiante == null || estudiante.getPadres() == null || estudiante.getPadres().isEmpty()) {
            return List.of();
        }
        return estudiante.getPadres().stream()
                .filter(p -> p != null && p.getNombre() != null && !p.getNombre().isBlank())
                .sorted((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.getNombre(), b.getNombre()))
                .map(p -> AsistenteApoyo.mapa(
                        "nombre", p.getNombre(),
                        "email", p.getEmail(),
                        "telefono", p.getTelefono()))
                .toList();
    }

    private static String unirUbicacion(Usuario estudiante) {
        List<String> partes = new ArrayList<>();
        if (estudiante.getProvincia() != null && !estudiante.getProvincia().isBlank()) {
            partes.add(estudiante.getProvincia().trim());
        }
        if (estudiante.getCanton() != null && !estudiante.getCanton().isBlank()) {
            partes.add(estudiante.getCanton().trim());
        }
        if (estudiante.getDistrito() != null && !estudiante.getDistrito().isBlank()) {
            partes.add(estudiante.getDistrito().trim());
        }
        return String.join(", ", partes);
    }

    private static List<String> materiasEspecialesDe(Usuario estudiante, Long direccionId) {
        if (estudiante == null || estudiante.getMateriasEspeciales() == null
                || estudiante.getMateriasEspeciales().isEmpty()) {
            return List.of();
        }
        return estudiante.getMateriasEspeciales().stream()
                .filter(m -> m != null && m.getNombre() != null
                        && (m.getDireccion() == null || direccionId.equals(m.getDireccion().getId())))
                .map(Materia::getNombre)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private static boolean esVerdadero(Object valor) {
        if (valor == null) {
            return false;
        }
        return Boolean.TRUE.equals(valor) || "true".equalsIgnoreCase(valor.toString().trim());
    }

    private static boolean coincideNombre(String nombreCompleto, String[] tokens) {
        if (nombreCompleto == null) {
            return false;
        }
        String normalizado = AsistenteApoyo.normalizar(nombreCompleto);
        for (String token : tokens) {
            if (!token.isEmpty() && !normalizado.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private Usuario visible(ContextoAsistente ctx, Long estudianteId) {
        if (estudianteId == null) {
            throw new ErrorHerramienta("Falta el estudiante_id; búscalo primero con buscar_estudiantes.");
        }
        Usuario estudiante = visibles(ctx).get(estudianteId);
        if (estudiante == null) {
            throw new ErrorHerramienta("El usuario no tiene acceso a ese estudiante, o no existe en esta dirección.");
        }
        return estudiante;
    }

    private Map<Long, Usuario> visibles(ContextoAsistente ctx) {
        Map<Long, Usuario> visibles = new LinkedHashMap<>();
        Long direccionId = ctx.direccionId();
        if (ctx.esGestionEscolar()) {
            dashboardService.estudiantesActivosConNivel(direccionId, null)
                    .forEach(estudiante -> visibles.put(estudiante.getId(), estudiante));
        } else if (ctx.esDocente()) {
            for (NivelAcademico nivel : docenteGuiaService.listarSecciones(direccionId, ctx.usuarioId())) {
                dashboardService.estudiantesActivosConNivel(direccionId, nivel.getId())
                        .forEach(estudiante -> visibles.put(estudiante.getId(), estudiante));
            }
        } else if (ctx.esPadre()) {
            for (Usuario hijo : dashboardService.estudiantesDelPadre(ctx.usuarioId())) {
                dashboardService.estudianteActivoEnDireccion(hijo.getId(), direccionId)
                        .ifPresent(estudiante -> visibles.put(estudiante.getId(), estudiante));
            }
        } else if (ctx.esEstudiante()) {
            dashboardService.estudianteActivoEnDireccion(ctx.usuarioId(), direccionId)
                    .ifPresent(estudiante -> visibles.put(estudiante.getId(), estudiante));
        }
        if (!ctx.esGestionEscolar()) {
            visibles.values().removeIf(estudiante -> estudiante.getNivelAcademico() == null);
        }
        return visibles;
    }
}
