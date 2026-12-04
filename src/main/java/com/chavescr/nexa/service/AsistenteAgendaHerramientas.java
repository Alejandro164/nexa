package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.PanelInicio;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.Recordatorio;
import com.chavescr.nexa.entity.TareaPlanTrabajo;

/** Calendario que ya ve la agenda, y los planes y recordatorios del personal. */
@Service
public class AsistenteAgendaHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_DIAS = 62;
    private static final int MAX_EVENTOS = 60;
    private static final int MAX_FILAS = 40;

    private final DashboardService dashboardService;
    private final PlanTrabajoService planTrabajoService;
    private final RecordatorioService recordatorioService;

    public AsistenteAgendaHerramientas(DashboardService dashboardService, PlanTrabajoService planTrabajoService,
            RecordatorioService recordatorioService) {
        this.dashboardService = dashboardService;
        this.planTrabajoService = planTrabajoService;
        this.recordatorioService = recordatorioService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(agenda(), planes(), recordatorios());
    }

    private HerramientaAsistente agenda() {
        return AsistenteApoyo.lectura("agenda",
                "Actividades de la agenda institucional y del calendario del MEP entre dos fechas (máximo 62 días). "
                        + "El personal también ve las tareas del plan que el calendario ya incluye.",
                Map.of(
                        "desde", AsistenteApoyo.prop("string", "Fecha inicial AAAA-MM-DD. Sin indicarla, hoy."),
                        "hasta", AsistenteApoyo.prop("string", "Fecha final AAAA-MM-DD. Sin indicarla, 7 días después.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    LocalDate inicio = AsistenteApoyo.fecha(entrada.get("desde"));
                    LocalDate fin = AsistenteApoyo.fecha(entrada.get("hasta"));
                    LocalDate desde = inicio != null ? inicio : LocalDate.now(DashboardService.ZONA);
                    LocalDate hasta = fin != null ? fin : desde.plusDays(DashboardService.DIAS_AGENDA);
                    if (hasta.isBefore(desde)) {
                        throw new ErrorHerramienta("La fecha final es anterior a la inicial.");
                    }
                    if (ChronoUnit.DAYS.between(desde, hasta) > MAX_DIAS) {
                        throw new ErrorHerramienta("El rango máximo es de " + MAX_DIAS + " días.");
                    }
                    boolean conTareas = ctx.esGestionEscolar() || ctx.esDocente();
                    List<Map<String, Object>> eventos = new ArrayList<>();
                    for (PanelInicio.EventoAgenda evento : dashboardService.agendaEntre(ctx.direccionId(),
                            ctx.usuarioId(), desde, hasta, conTareas, MAX_EVENTOS)) {
                        Map<String, Object> fila = new LinkedHashMap<>();
                        fila.put("fecha", evento.fecha());
                        fila.put("fin", evento.fin());
                        fila.put("hora", evento.hora());
                        fila.put("titulo", evento.titulo());
                        fila.put("tipo", evento.tipoEtiqueta());
                        eventos.add(fila);
                    }
                    Map<String, Object> respuesta = new LinkedHashMap<>();
                    respuesta.put("desde", desde);
                    respuesta.put("hasta", hasta);
                    respuesta.put("eventos", eventos);
                    return respuesta;
                });
    }

    private HerramientaAsistente planes() {
        return AsistenteApoyo.lectura("planes_de_trabajo",
                "Planes de trabajo de la dirección y sus tareas: nombre, fechas y estado. Solo el personal.",
                Map.of(), List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> planes = new ArrayList<>();
                    for (PlanTrabajo plan : planTrabajoService.listarPlanesTrabajo(ctx.direccionId())) {
                        if (planes.size() >= MAX_FILAS) {
                            break;
                        }
                        planes.add(AsistenteApoyo.mapa("nombre", plan.getNombre(), "inicio", plan.getFechaInicio(),
                                "fin", plan.getFechaFin(), "estado", String.valueOf(plan.getEstado())));
                    }
                    List<Map<String, Object>> tareas = new ArrayList<>();
                    for (TareaPlanTrabajo tarea : planTrabajoService.listarTareasDireccion(ctx.direccionId())) {
                        if (tareas.size() >= MAX_FILAS) {
                            break;
                        }
                        String responsable = tarea.getMiembro() != null && tarea.getMiembro().getUsuario() != null
                                ? tarea.getMiembro().getUsuario().getNombre() : "";
                        tareas.add(AsistenteApoyo.mapa("titulo", tarea.getTitulo(), "estado",
                                String.valueOf(tarea.getEstado()), "inicio", tarea.getFechaInicio(), "limite",
                                tarea.getFechaLimite(), "responsable", responsable,
                                "plan", tarea.getPlanTrabajo() == null ? "" : tarea.getPlanTrabajo().getNombre()));
                    }
                    return AsistenteApoyo.mapa("planes", planes, "tareas", tareas);
                });
    }

    private HerramientaAsistente recordatorios() {
        return AsistenteApoyo.lectura("recordatorios",
                "Recordatorios del usuario: título, fecha límite y estado. Solo el personal.",
                Map.of(), List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Recordatorio recordatorio : recordatorioService.listarRecordatorios(ctx.direccionId(),
                            ctx.usuarioId())) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("titulo", recordatorio.getTitulo(), "descripcion",
                                recordatorio.getDescripcion(), "limite", recordatorio.getFechaLimite(), "estado",
                                String.valueOf(recordatorio.getEstado())));
                    }
                    return AsistenteApoyo.mapa("recordatorios", filas);
                });
    }
}
