package com.chavescr.nexa.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;

/** Resumen del día y rendimiento del período, los dos paneles de Inicio. */
@Service
public class AsistenteInicioHerramientas implements ProveedorHerramientasAsistente {

    private final DashboardService dashboardService;

    public AsistenteInicioHerramientas(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(resumen(), rendimiento());
    }

    private HerramientaAsistente resumen() {
        return AsistenteApoyo.lectura("resumen_de_hoy",
                "Resumen del día, igual al inicio de Nexa: asistencia o lecciones, pendientes, período y agenda. "
                        + "La dirección ve el centro; el docente, lo suyo; la familia, a sus estudiantes.",
                Map.of(), List.of(),
                ctx -> ctx.esGestion() || ctx.esDocente() || ctx.esPadre() || ctx.esEstudiante(),
                (entrada, ctx) -> {
                    if (ctx.esGestion()) {
                        return dashboardService.direccion(ctx.direccionId(), ctx.usuarioId());
                    }
                    if (ctx.esDocente()) {
                        return dashboardService.docente(ctx.direccionId(), ctx.usuarioId());
                    }
                    if (ctx.esPadre() || ctx.esEstudiante()) {
                        return dashboardService.familia(ctx.direccionId(), ctx.usuarioId(), ctx.esEstudiante() && !ctx.esPadre());
                    }
                    throw new ErrorHerramienta("El usuario no tiene un rol con resumen del día.");
                });
    }

    private HerramientaAsistente rendimiento() {
        return AsistenteApoyo.lectura("rendimiento_del_periodo",
                "Rendimiento de toda la dirección en el período vigente: estudiantes bajo la nota de aprobación "
                        + "y las secciones con el promedio más bajo. Solo quien ve el panel de la dirección.",
                Map.of(), List.of(),
                ContextoAsistente::esGestion,
                (entrada, ctx) -> {
                    if (!ctx.esGestion()) {
                        throw new ErrorHerramienta("La herramienta rendimiento_del_periodo no está disponible.");
                    }
                    return dashboardService.rendimiento(ctx.direccionId());
                });
    }
}
