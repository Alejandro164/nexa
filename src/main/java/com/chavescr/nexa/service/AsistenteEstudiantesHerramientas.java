package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.PanelInicio;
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
                "Busca estudiantes que el usuario puede consultar, por nombre o sección. Devuelve id, nombre y "
                        + "sección (máximo 30). Úsala para obtener el id antes de pedir el resumen.",
                Map.of(
                        "nombre", AsistenteApoyo.prop("string", "Parte del nombre o apellido."),
                        "seccion", AsistenteApoyo.prop("string", "Grado y sección, por ejemplo 8-2.")),
                List.of(),
                this::puedeBuscar,
                (entrada, ctx) -> buscar(ctx, AsistenteApoyo.texto(entrada.get("nombre")),
                        AsistenteApoyo.texto(entrada.get("seccion"))));
    }

    private HerramientaAsistente resumen() {
        return AsistenteApoyo.lectura("resumen_de_estudiante",
                "Cómo va un estudiante en el período vigente: nota de cada materia, promedio, conducta, ausencias, "
                        + "tardías, llamadas y boletas. Solo si esa persona ya puede abrir al estudiante.",
                Map.of("estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante.")),
                List.of("estudiante_id"),
                this::puedeBuscar,
                (entrada, ctx) -> {
                    Usuario estudiante = visible(ctx, AsistenteApoyo.numero(entrada.get("estudiante_id")));
                    List<PanelInicio.Estudiante> resumen = dashboardService.resumenEstudiantes(ctx.direccionId(),
                            List.of(estudiante));
                    if (resumen.isEmpty()) {
                        return Map.of("nota", "No hay datos del período para este estudiante.");
                    }
                    Map<String, Object> fila = new LinkedHashMap<>();
                    fila.put("estudiante", resumen.get(0));
                    if (ctx.esGestionEscolar()) {
                        fila.put("cedula", estudiante.getCedula());
                    }
                    return fila;
                });
    }

    private boolean puedeBuscar(ContextoAsistente ctx) {
        return ctx.esGestionEscolar() || ctx.esDocente() || ctx.esPadre() || ctx.esEstudiante();
    }

    private Map<String, Object> buscar(ContextoAsistente ctx, String nombre, String seccion) {
        Long nivelId = null;
        if (seccion != null) {
            nivelId = AsistenteApoyo.nivelPorSeccion(
                    configuracionAcademicaService.listarNivelesActivos(ctx.direccionId()), seccion).getId();
        }
        String buscado = nombre == null ? null : AsistenteApoyo.normalizar(nombre);
        String[] tokens = buscado == null ? null : buscado.split("\\s+");
        List<Map<String, Object>> encontrados = new ArrayList<>();
        int total = 0;
        for (Usuario estudiante : visibles(ctx).values()) {
            if (nivelId != null && (estudiante.getNivelAcademico() == null
                    || !nivelId.equals(estudiante.getNivelAcademico().getId()))) {
                continue;
            }
            if (tokens != null && !coincideNombre(estudiante.getNombre(), tokens)) {
                continue;
            }
            total++;
            if (encontrados.size() < MAX_ESTUDIANTES) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("id", estudiante.getId());
                fila.put("nombre", estudiante.getNombre());
                fila.put("seccion", AsistenteApoyo.seccionDe(estudiante.getNivelAcademico()));
                encontrados.add(fila);
            }
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("total", total);
        respuesta.put("estudiantes", encontrados);
        if (total > encontrados.size()) {
            respuesta.put("nota", "Hay más resultados; afina la búsqueda por nombre o sección.");
        }
        return respuesta;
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
        visibles.values().removeIf(estudiante -> estudiante.getNivelAcademico() == null);
        return visibles;
    }
}
