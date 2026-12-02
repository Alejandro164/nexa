package com.chavescr.nexa.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.entity.Usuario;

/** Lecciones de un día, el mismo corte que el horario corto del inicio. */
@Service
public class AsistenteLeccionesHerramientas implements ProveedorHerramientasAsistente {

    private static final List<String> DIAS = List.of("LUNES", "MARTES", "MIERCOLES", "JUEVES", "VIERNES", "SABADO");

    private final DashboardService dashboardService;
    private final ConfiguracionAcademicaService configuracionAcademicaService;

    public AsistenteLeccionesHerramientas(DashboardService dashboardService,
            ConfiguracionAcademicaService configuracionAcademicaService) {
        this.dashboardService = dashboardService;
        this.configuracionAcademicaService = configuracionAcademicaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(AsistenteApoyo.lectura("lecciones_del_dia",
                "Lecciones de un día: hora, materia, sección, docente y aula, y si hoy ya se pasó lista. "
                        + "La dirección puede indicar una sección. El docente ve las suyas. La familia, las del estudiante.",
                Map.of(
                        "dia", AsistenteApoyo.prop("string", "LUNES a SABADO. Sin indicarlo, hoy."),
                        "seccion", AsistenteApoyo.prop("string", "Grado y sección, por ejemplo 8-2. Solo dirección."),
                        "estudiante_id", AsistenteApoyo.prop("integer", "Hijo cuyo horario se consulta.")),
                List.of(),
                ContextoAsistente::veEscolar,
                this::lecciones));
    }

    private Object lecciones(Map<String, Object> entrada, ContextoAsistente ctx) {
        String dia = AsistenteApoyo.texto(entrada.get("dia"));
        String elegido = dia == null
                ? DashboardService.diaDeHoy()
                : AsistenteApoyo.normalizar(dia).toUpperCase(Locale.ROOT);
        if (elegido.isEmpty() || "DOMINGO".equals(elegido)) {
            return Map.of("nota", "Los domingos no hay lecciones.");
        }
        if (!DIAS.contains(elegido)) {
            throw new ErrorHerramienta("El día debe ser uno de " + DIAS + ".");
        }
        Long docenteId = null;
        Long nivelId = null;
        if (ctx.esGestionEscolar()) {
            String seccion = AsistenteApoyo.texto(entrada.get("seccion"));
            Long estudianteId = AsistenteApoyo.numero(entrada.get("estudiante_id"));
            if (seccion != null) {
                nivelId = AsistenteApoyo.nivelPorSeccion(
                        configuracionAcademicaService.listarNivelesActivos(ctx.direccionId()), seccion).getId();
            } else if (estudianteId != null) {
                Usuario estudiante = dashboardService.estudianteActivoEnDireccion(estudianteId, ctx.direccionId())
                        .orElseThrow(() -> new ErrorHerramienta(
                                "El usuario no tiene acceso a ese estudiante, o no existe en esta dirección."));
                nivelId = estudiante.getNivelAcademico() == null ? null : estudiante.getNivelAcademico().getId();
            }
        } else if (ctx.esDocente()) {
            docenteId = ctx.usuarioId();
        } else if (ctx.esPadre() || ctx.esEstudiante()) {
            Long estudianteId = AsistenteApoyo.numero(entrada.get("estudiante_id"));
            Usuario estudiante = estudianteDeFamilia(ctx, estudianteId);
            nivelId = estudiante.getNivelAcademico().getId();
        } else {
            throw new ErrorHerramienta("La herramienta lecciones_del_dia no está disponible.");
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("dia", elegido);
        respuesta.put("esHoy", elegido.equals(DashboardService.diaDeHoy()));
        respuesta.put("lecciones", dashboardService.leccionesDelDia(ctx.direccionId(), elegido, docenteId, nivelId));
        return respuesta;
    }

    private Usuario estudianteDeFamilia(ContextoAsistente ctx, Long estudianteId) {
        if (ctx.esEstudiante()) {
            return dashboardService.estudianteActivoEnDireccion(ctx.usuarioId(), ctx.direccionId())
                    .orElseThrow(() -> new ErrorHerramienta("No hay un estudiante con sección en esta dirección."));
        }
        List<Usuario> hijos = dashboardService.estudiantesDelPadre(ctx.usuarioId()).stream()
                .map(hijo -> dashboardService.estudianteActivoEnDireccion(hijo.getId(), ctx.direccionId()).orElse(null))
                .filter(hijo -> hijo != null && hijo.getNivelAcademico() != null)
                .toList();
        if (estudianteId != null) {
            return hijos.stream().filter(hijo -> estudianteId.equals(hijo.getId())).findFirst()
                    .orElseThrow(() -> new ErrorHerramienta(
                            "El usuario no tiene acceso a ese estudiante, o no existe en esta dirección."));
        }
        if (hijos.size() == 1) {
            return hijos.get(0);
        }
        if (hijos.isEmpty()) {
            throw new ErrorHerramienta("No hay estudiantes con sección asociados a este usuario.");
        }
        throw new ErrorHerramienta("Hay varios estudiantes; indica el estudiante_id.");
    }
}
