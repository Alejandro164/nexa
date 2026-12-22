package com.chavescr.nexa.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.DiaCalendarioDTO;
import com.chavescr.nexa.dto.EventoCalendarioDTO;
import com.chavescr.nexa.dto.EventoMepDTO;
import com.chavescr.nexa.dto.SemanaCalendarioDTO;
import com.chavescr.nexa.entity.Recordatorio;
import com.chavescr.nexa.entity.ReunionAgenda;
import com.chavescr.nexa.entity.TareaPlanTrabajo;

/**
 * Agrega tareas, reuniones, recordatorios y actividades institucionales en un
 * único modelo de eventos para las vistas del calendario (mes, semana, día, agenda).
 */
@Service
public class CalendarioService {

    private final PlanTrabajoService planTrabajoService;
    private final RecordatorioService recordatorioService;
    private final ReunionAgendaService reunionService;
    private final ActividadInstitucionalService actividadInstitucionalService;

    public CalendarioService(PlanTrabajoService planTrabajoService,
            RecordatorioService recordatorioService,
            ActividadInstitucionalService actividadInstitucionalService,
            ReunionAgendaService reunionService) {
        this.reunionService = reunionService;
        this.planTrabajoService = planTrabajoService;
        this.recordatorioService = recordatorioService;
        this.actividadInstitucionalService = actividadInstitucionalService;
    }

    public List<SemanaCalendarioDTO> construirMes(Long direccionId, Long usuarioId, LocalDate referencia) {
        LocalDate primerDiaMes = referencia.withDayOfMonth(1);
        LocalDate ultimoDiaMes = referencia.withDayOfMonth(referencia.lengthOfMonth());
        LocalDate inicioGrid = primerDiaMes.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate finGrid = ultimoDiaMes.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));

        Map<LocalDate, List<EventoCalendarioDTO>> eventosPorDia =
                agruparEventos(direccionId, usuarioId, inicioGrid, finGrid);

        List<SemanaCalendarioDTO> semanas = new ArrayList<>();
        List<DiaCalendarioDTO> diasSemana = new ArrayList<>();
        for (LocalDate cursor = inicioGrid; !cursor.isAfter(finGrid); cursor = cursor.plusDays(1)) {
            boolean otroMes = cursor.getMonthValue() != referencia.getMonthValue()
                    || cursor.getYear() != referencia.getYear();
            diasSemana.add(new DiaCalendarioDTO(cursor, otroMes, cursor.equals(LocalDate.now()),
                    eventosPorDia.getOrDefault(cursor, List.of())));
            if (diasSemana.size() == 7) {
                semanas.add(new SemanaCalendarioDTO(diasSemana));
                diasSemana = new ArrayList<>();
            }
        }
        return semanas;
    }

    /** Grilla de días simple (sin eventos) para el mini-calendario del sidebar. */
    public List<List<DiaCalendarioDTO>> construirMesSimple(LocalDate referencia) {
        LocalDate primerDiaMes = referencia.withDayOfMonth(1);
        LocalDate ultimoDiaMes = referencia.withDayOfMonth(referencia.lengthOfMonth());
        LocalDate inicioGrid = primerDiaMes.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate finGrid = ultimoDiaMes.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        LocalDate inicioSemanaRef = referencia.with(DayOfWeek.MONDAY);
        LocalDate finSemanaRef = referencia.with(DayOfWeek.SUNDAY);

        List<List<DiaCalendarioDTO>> semanas = new ArrayList<>();
        List<DiaCalendarioDTO> semanaActual = new ArrayList<>();
        for (LocalDate cursor = inicioGrid; !cursor.isAfter(finGrid); cursor = cursor.plusDays(1)) {
            boolean otroMes = cursor.getMonthValue() != referencia.getMonthValue()
                    || cursor.getYear() != referencia.getYear();
            boolean enSemanaActual = !cursor.isBefore(inicioSemanaRef) && !cursor.isAfter(finSemanaRef);
            semanaActual.add(new DiaCalendarioDTO(cursor, otroMes, cursor.equals(LocalDate.now()), List.of(),
                    enSemanaActual));
            if (semanaActual.size() == 7) {
                semanas.add(semanaActual);
                semanaActual = new ArrayList<>();
            }
        }
        return semanas;
    }

    public SemanaCalendarioDTO construirSemana(Long direccionId, Long usuarioId, LocalDate referencia) {
        LocalDate inicioSemana = referencia.with(DayOfWeek.MONDAY);
        LocalDate finSemana = referencia.with(DayOfWeek.SUNDAY);
        Map<LocalDate, List<EventoCalendarioDTO>> eventosPorDia =
                agruparEventos(direccionId, usuarioId, inicioSemana, finSemana);

        List<DiaCalendarioDTO> dias = new ArrayList<>();
        for (LocalDate cursor = inicioSemana; !cursor.isAfter(finSemana); cursor = cursor.plusDays(1)) {
            dias.add(new DiaCalendarioDTO(cursor, false, cursor.equals(LocalDate.now()),
                    eventosPorDia.getOrDefault(cursor, List.of())));
        }
        return new SemanaCalendarioDTO(dias);
    }

    public DiaCalendarioDTO construirDia(Long direccionId, Long usuarioId, LocalDate referencia) {
        Map<LocalDate, List<EventoCalendarioDTO>> eventosPorDia =
                agruparEventos(direccionId, usuarioId, referencia, referencia);
        return new DiaCalendarioDTO(referencia, false, referencia.equals(LocalDate.now()),
                eventosPorDia.getOrDefault(referencia, List.of()));
    }

    public List<DiaCalendarioDTO> construirAgenda(Long direccionId, Long usuarioId, LocalDate referencia) {
        return construirMes(direccionId, usuarioId, referencia).stream()
                .flatMap(semana -> semana.getDias().stream())
                .filter(dia -> !dia.isOtroMes())
                .filter(dia -> !dia.getEventos().isEmpty())
                .toList();
    }

    /**
     * Eventos de cada día entre {@code desde} y {@code hasta}, ordenados por fecha. Sin
     * {@code conTareas} quedan fuera las tareas del plan de trabajo (son del personal, no de las familias).
     */
    public Map<LocalDate, List<EventoCalendarioDTO>> eventosEntre(Long direccionId, Long usuarioId,
            LocalDate desde, LocalDate hasta, boolean conTareas) {
        return new TreeMap<>(agruparEventos(direccionId, usuarioId, desde, hasta, conTareas));
    }

    private Map<LocalDate, List<EventoCalendarioDTO>> agruparEventos(Long direccionId, Long usuarioId,
            LocalDate desde, LocalDate hasta) {
        return agruparEventos(direccionId, usuarioId, desde, hasta, true);
    }

    private Map<LocalDate, List<EventoCalendarioDTO>> agruparEventos(Long direccionId, Long usuarioId,
            LocalDate desde, LocalDate hasta, boolean conTareas) {
        Map<LocalDate, List<EventoCalendarioDTO>> mapa = new LinkedHashMap<>();

        for (TareaPlanTrabajo t : conTareas ? planTrabajoService.misTareas(direccionId, usuarioId)
                : List.<TareaPlanTrabajo>of()) {
            LocalDate f = t.getFechaCalendario();
            if (f != null && !f.isBefore(desde) && !f.isAfter(hasta)) {
                mapa.computeIfAbsent(f, k -> new ArrayList<>())
                        .add(EventoCalendarioDTO.deTarea(t.getTitulo(), t.getDescripcion(), f));
            }
        }

        for (ReunionAgenda reunion : reunionService.confirmadas(direccionId, usuarioId, desde, hasta)) {
            String nombre = reunion.getSolicitante().getId().equals(usuarioId)
                    ? reunion.getInvitado().getNombre() : reunion.getSolicitante().getNombre();
            LocalDate fecha = reunion.getInicio().toLocalDate();
            String detalle = "Hasta las " + reunion.getFin().toLocalTime()
                    + (reunion.isVirtual() ? " · Virtual" : " · " + reunion.getUbicacion());
            mapa.computeIfAbsent(fecha, k -> new ArrayList<>())
                    .add(EventoCalendarioDTO.deReunion("Reunión con " + nombre, detalle, fecha,
                            reunion.getInicio().toLocalTime(), reunion.isVirtual() ? reunion.getUbicacion() : null));
        }

        for (Recordatorio r : recordatorioService.listarRecordatorios(direccionId, usuarioId)) {
            LocalDate f = r.getFechaLimite().toLocalDate();
            if (!f.isBefore(desde) && !f.isAfter(hasta)) {
                mapa.computeIfAbsent(f, k -> new ArrayList<>())
                        .add(EventoCalendarioDTO.deRecordatorio(r.getTitulo(), r.getDescripcion(), f,
                                r.getFechaLimite().toLocalTime()));
            }
        }

        for (EventoMepDTO ev : actividadInstitucionalService.listarEventosEnRango(direccionId, desde, hasta)) {
            // Un evento de varios días aparece como una etiqueta en cada día que dura (dentro del rango visible).
            String descripcion = descripcionEvento(ev);
            LocalDate primero = ev.getFechaInicio().isBefore(desde) ? desde : ev.getFechaInicio();
            LocalDate ultimo = ev.getFechaFin().isAfter(hasta) ? hasta : ev.getFechaFin();
            for (LocalDate dia = primero; !dia.isAfter(ultimo); dia = dia.plusDays(1)) {
                mapa.computeIfAbsent(dia, k -> new ArrayList<>())
                        .add(EventoCalendarioDTO.deInstitucional(ev.getTituloCalendario(), descripcion, dia,
                                ev.getLink(), ev.getFechaInicio(), ev.getFechaFin()));
            }
        }

        for (List<EventoCalendarioDTO> lista : mapa.values()) {
            lista.sort(Comparator.comparing(EventoCalendarioDTO::getHora,
                    Comparator.nullsFirst(Comparator.naturalOrder())));
        }

        return mapa;
    }

    /** Si la institución le cambió el título, el título original del MEP pasa a la descripción del detalle. */
    private String descripcionEvento(EventoMepDTO ev) {
        boolean tieneDescripcion = ev.getDescripcion() != null && !ev.getDescripcion().isBlank();
        if (!ev.isConTituloPersonalizado() || ev.isPropia()) {
            return ev.getDescripcion();
        }
        return tieneDescripcion ? ev.getTituloVisible() + "\n\n" + ev.getDescripcion() : ev.getTituloVisible();
    }
}
