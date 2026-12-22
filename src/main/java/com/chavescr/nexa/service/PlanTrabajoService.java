package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.MiembroPlanTrabajo;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MiembroPlanTrabajoRepository;
import com.chavescr.nexa.repository.PlanTrabajoRepository;
import com.chavescr.nexa.repository.TareaPlanTrabajoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional(rollbackFor = Exception.class)
public class PlanTrabajoService {

    private static final Logger log = LoggerFactory.getLogger(PlanTrabajoService.class);

    private final PlanTrabajoRepository planTrabajoRepository;
    private final MiembroPlanTrabajoRepository miembroRepository;
    private final TareaPlanTrabajoRepository tareaRepository;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;

    public PlanTrabajoService(PlanTrabajoRepository planTrabajoRepository,
                           MiembroPlanTrabajoRepository miembroRepository,
                           TareaPlanTrabajoRepository tareaRepository,
                           DireccionRepository direccionRepository,
                           UsuarioRepository usuarioRepository) {
        this.planTrabajoRepository = planTrabajoRepository;
        this.miembroRepository = miembroRepository;
        this.tareaRepository = tareaRepository;
        this.direccionRepository = direccionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<PlanTrabajo> listarPlanesTrabajo(Long direccionId) {
        return planTrabajoRepository.findByDireccionIdOrderByFechaCreacionDesc(direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PlanTrabajo obtenerPlanTrabajo(Long direccionId, Long id) {
        return planTrabajoRepository.findByIdAndDireccionId(id, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Plan de trabajo no encontrado"));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<PlanTrabajo> buscarPlanesTrabajo(Long direccionId, String filtro) {
        return planTrabajoRepository.findByDireccionIdOrderByFechaCreacionDesc(direccionId)
                .stream()
                .filter(p -> p.getNombre().toLowerCase().contains(filtro.toLowerCase()))
                .toList();
    }

    public PlanTrabajo guardarPlanTrabajo(Long direccionId, PlanTrabajo datos) {
        if (datos.getNombre() == null || datos.getNombre().isBlank()) {
            throw new IllegalArgumentException("El nombre del plan de trabajo es obligatorio");
        }
        if (datos.getFechaInicio() == null || datos.getFechaFin() == null) {
            throw new IllegalArgumentException("Indica las fechas de inicio y fin");
        }
        if (datos.getFechaFin().isBefore(datos.getFechaInicio())) {
            throw new IllegalArgumentException("La fecha final no puede ser anterior a la fecha inicial");
        }
        PlanTrabajo planTrabajo = datos.getId() == null
                ? new PlanTrabajo()
                : obtenerPlanTrabajo(direccionId, datos.getId());
        planTrabajo.setNombre(datos.getNombre().trim());
        planTrabajo.setDescripcion(datos.getDescripcion() != null ? datos.getDescripcion().trim() : null);
        planTrabajo.setObjetivo(datos.getObjetivo() != null ? datos.getObjetivo().trim() : "");
        planTrabajo.setFechaInicio(datos.getFechaInicio());
        planTrabajo.setFechaFin(datos.getFechaFin());
        planTrabajo.setDireccion(obtenerDireccion(direccionId));
        if (datos.getEstado() != null) {
            planTrabajo.setEstado(datos.getEstado());
        }
        PlanTrabajo guardado = planTrabajoRepository.save(planTrabajo);
        log.info("Plan de trabajo guardado: id={}, nombre={}", guardado.getId(), guardado.getNombre());
        return guardado;
    }

    public void eliminarPlanTrabajo(Long direccionId, Long id) {
        PlanTrabajo planTrabajo = obtenerPlanTrabajo(direccionId, id);
        // Conserva las tareas y sus responsables aunque desaparezca el plan.
        for (TareaPlanTrabajo tarea : tareaRepository.findByPlanTrabajoIdOrderByFechaLimiteAsc(id)) {
            tarea.setResponsableIndependiente(tarea.getResponsable());
            tarea.setMiembro(null);
            tarea.setPlanTrabajo(null);
        }
        tareaRepository.flush();
        planTrabajoRepository.delete(planTrabajo);
        log.info("Plan de trabajo eliminado: id={}", id);
    }

    public void toggleActivoPlanTrabajo(Long direccionId, Long id) {
        PlanTrabajo planTrabajo = obtenerPlanTrabajo(direccionId, id);
        planTrabajo.setActivo(!planTrabajo.getActivo());
        planTrabajoRepository.save(planTrabajo);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> listarPersonalActivo(Long direccionId) {
        return usuarioRepository.findActivosByDireccionId(direccionId);
    }

    public void guardarConMiembros(Long direccionId, PlanTrabajo datos, List<Long> usuarioIds) {
        Long planTrabajoId = guardarPlanTrabajo(direccionId, datos).getId();
        if (usuarioIds == null) usuarioIds = List.of();
        for (MiembroPlanTrabajo miembro : listarMiembros(planTrabajoId)) {
            if (!usuarioIds.contains(miembro.getUsuario().getId())) {
                eliminarMiembro(direccionId, planTrabajoId, miembro.getId());
            }
        }
        for (Long uid : usuarioIds) {
            if (!miembroRepository.existsByPlanTrabajoIdAndUsuarioId(planTrabajoId, uid)) {
                agregarMiembro(direccionId, planTrabajoId, uid, "MIEMBRO");
            }
        }
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Long> listarIdsMiembros(Long planTrabajoId) {
        return listarMiembros(planTrabajoId).stream()
                .map(m -> m.getUsuario().getId()).toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MiembroPlanTrabajo> listarMiembros(Long planTrabajoId) {
        return miembroRepository.findByPlanTrabajoIdOrderByFechaAsignacionDesc(planTrabajoId);
    }

    public MiembroPlanTrabajo agregarMiembro(Long direccionId, Long planTrabajoId, Long usuarioId, String rol) {
        PlanTrabajo planTrabajo = obtenerPlanTrabajo(direccionId, planTrabajoId);
        if (miembroRepository.existsByPlanTrabajoIdAndUsuarioId(planTrabajoId, usuarioId)) {
            throw new IllegalArgumentException("El usuario ya es miembro del plan de trabajo");
        }
        Usuario usuario = usuarioRepository.findActivoByIdAndDireccionId(usuarioId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        MiembroPlanTrabajo miembro = new MiembroPlanTrabajo();
        miembro.setPlanTrabajo(planTrabajo);
        miembro.setUsuario(usuario);
        miembro.setRol(rol != null ? MiembroPlanTrabajo.RolPlanTrabajo.valueOf(rol) : MiembroPlanTrabajo.RolPlanTrabajo.MIEMBRO);
        MiembroPlanTrabajo guardado = miembroRepository.save(miembro);
        log.info("Miembro agregado al plan de trabajo: miembroId={}, planTrabajoId={}", guardado.getId(), planTrabajoId);
        return guardado;
    }

    public void eliminarMiembro(Long direccionId, Long planTrabajoId, Long miembroId) {
        obtenerPlanTrabajo(direccionId, planTrabajoId);
        MiembroPlanTrabajo miembro = miembroRepository.findByIdAndPlanTrabajoId(miembroId, planTrabajoId)
                .orElseThrow(() -> new IllegalArgumentException("Miembro no encontrado"));
        listarTareasDeMiembro(miembroId).forEach(tarea -> tarea.setMiembro(null));
        tareaRepository.flush();
        miembroRepository.delete(miembro);
        log.info("Miembro eliminado: miembroId={}", miembroId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<TareaPlanTrabajo> listarTareasDeMiembro(Long miembroId) {
        return tareaRepository.findByMiembroIdOrderByFechaLimiteAsc(miembroId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public MiembroPlanTrabajo obtenerMiembro(Long direccionId, Long miembroId) {
        MiembroPlanTrabajo miembro = miembroRepository.findById(miembroId)
                .orElseThrow(() -> new IllegalArgumentException("Miembro no encontrado"));
        if (!miembro.getPlanTrabajo().getDireccion().getId().equals(direccionId)) {
            throw new IllegalArgumentException("Miembro no encontrado");
        }
        return miembro;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public TareaPlanTrabajo obtenerTarea(Long planTrabajoId, Long tareaId) {
        return tareaRepository.findByIdAndPlanTrabajoId(tareaId, planTrabajoId)
                .orElseThrow(() -> new IllegalArgumentException("Tarea no encontrada"));
    }

    public void cambiarEstadoTarea(Long direccionId, Long tareaId, TareaPlanTrabajo.EstadoTarea nuevoEstado) {
        TareaPlanTrabajo tarea = obtenerTareaDireccion(direccionId, tareaId);
        tarea.setEstado(nuevoEstado);
        if (nuevoEstado == TareaPlanTrabajo.EstadoTarea.FINALIZADO) {
            tarea.setFechaCompletada(LocalDateTime.now());
        } else {
            tarea.setFechaCompletada(null);
        }
        tareaRepository.save(tarea);
    }

    public void eliminarTarea(Long planTrabajoId, Long miembroId, Long tareaId) {
        TareaPlanTrabajo tarea = obtenerTarea(planTrabajoId, tareaId);
        if (tarea.getMiembro() == null || !miembroId.equals(tarea.getMiembro().getId())) {
            throw new IllegalArgumentException("La tarea no pertenece al miembro indicado");
        }
        tareaRepository.delete(tarea);
    }

    // ─── Tareas generales (vista agenda) ──────────────────────────────────────

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<TareaPlanTrabajo> listarTareasDireccion(Long direccionId) {
        return tareaRepository.findByDireccionIdOrderByFechaLimiteAscIdAsc(direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public TareaPlanTrabajo obtenerTareaDireccion(Long direccionId, Long tareaId) {
        return tareaRepository.findByIdAndDireccion_Id(tareaId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Tarea no encontrada"));
    }

    public TareaPlanTrabajo guardarTareaGeneral(Long direccionId, Long tareaId,
            Long planTrabajoId, Long usuarioId, String titulo, String descripcion,
            LocalDate fechaLimite, TareaPlanTrabajo.EstadoTarea estado, TareaPlanTrabajo.PrioridadTarea prioridad) {
        TareaPlanTrabajo tarea = tareaId == null ? new TareaPlanTrabajo() : obtenerTareaDireccion(direccionId, tareaId);
        if (titulo == null || titulo.isBlank() || titulo.length() > 200) {
            throw new IllegalArgumentException("Escribe un título de hasta 200 caracteres");
        }
        if (fechaLimite == null || (tarea.getFechaInicio() != null && fechaLimite.isBefore(tarea.getFechaInicio()))) {
            throw new IllegalArgumentException("El vencimiento debe ser igual o posterior al inicio de la tarea");
        }
        PlanTrabajo plan = planTrabajoId == null ? null : obtenerPlanTrabajo(direccionId, planTrabajoId);
        Usuario responsable = usuarioId == null ? null : usuarioRepository.findActivoByIdAndDireccionId(usuarioId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("El responsable no está disponible en esta dirección"));
        MiembroPlanTrabajo miembro = null;
        if (plan != null && responsable != null) {
            miembro = listarMiembros(planTrabajoId).stream()
                    .filter(m -> m.getUsuario().getId().equals(usuarioId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("El responsable debe ser miembro del plan seleccionado"));
        }
        Long responsablePrevio = tarea.getResponsable() == null ? null : tarea.getResponsable().getId();
        if (!java.util.Objects.equals(responsablePrevio, usuarioId)) tarea.setRecordatorioEnviado(false);
        tarea.setDireccion(obtenerDireccion(direccionId));
        tarea.setPlanTrabajo(plan);
        tarea.setMiembro(miembro);
        tarea.setResponsableIndependiente(plan == null ? responsable : null);
        if (responsable != null) tarea.getColaboradores().removeIf(u -> u.getId().equals(usuarioId));
        tarea.setTitulo(titulo.trim());
        tarea.setDescripcion(descripcion != null ? descripcion.trim() : null);
        if (!fechaLimite.equals(tarea.getFechaLimite())) {
            tarea.setRecordatorioEnviado(false);
        }
        tarea.setFechaLimite(fechaLimite);
        tarea.setEstado(estado != null ? estado : TareaPlanTrabajo.EstadoTarea.PENDIENTE);
        if (!tarea.getEstado().isCerrado()) {
            tarea.setFechaCompletada(null);
        } else if (tarea.getFechaCompletada() == null) {
            tarea.setFechaCompletada(LocalDateTime.now());
        }
        tarea.setPrioridad(prioridad != null ? prioridad : TareaPlanTrabajo.PrioridadTarea.MEDIA);
        return tareaRepository.save(tarea);
    }

    public void eliminarTareaGeneral(Long direccionId, Long tareaId) {
        TareaPlanTrabajo tarea = obtenerTareaDireccion(direccionId, tareaId);
        tareaRepository.delete(tarea);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<String, Object> obtenerDashboard(Long direccionId, Long planTrabajoId) {
        PlanTrabajo planTrabajo = obtenerPlanTrabajo(direccionId, planTrabajoId);
        List<MiembroPlanTrabajo> miembros = miembroRepository.findByPlanTrabajoIdOrderByFechaAsignacionDesc(planTrabajoId);

        Map<String, Object> dashboard = new LinkedHashMap<>();
        dashboard.put("planTrabajoNombre", planTrabajo.getNombre());
        dashboard.put("objetivo", planTrabajo.getObjetivo());
        dashboard.put("estado", planTrabajo.getEstado().getEtiqueta());
        dashboard.put("fechaInicio", planTrabajo.getFechaInicio());
        dashboard.put("fechaFin", planTrabajo.getFechaFin());
        dashboard.put("totalMiembros", miembros.size());

        int totalTareas = 0;
        int tareasCompletadas = 0;
        double sumaCalificaciones = 0;
        int tareasConCalificacion = 0;
        int tareasATiempo = 0;
        int tareasTarde = 0;

        List<Map<String, Object>> rendimientoMiembros = new ArrayList<>();
        Map<Long, List<TareaPlanTrabajo>> porMiembro = tareaRepository.findByPlanTrabajoIdOrderByFechaLimiteAsc(planTrabajoId)
                .stream().collect(java.util.stream.Collectors.groupingBy(t -> t.getMiembro() == null ? 0L : t.getMiembro().getId()));
        List<MiembroPlanTrabajo> filas = new ArrayList<>(miembros);
        if (porMiembro.containsKey(0L)) filas.add(null);
        for (MiembroPlanTrabajo miembro : filas) {
            List<TareaPlanTrabajo> tareas = porMiembro.getOrDefault(miembro == null ? 0L : miembro.getId(), List.of());
            int completadas = 0, vencidas = 0, pendientes = 0, enProgreso = 0;
            double sumaNotas = 0;
            int conNota = 0, aTiempo = 0, tarde = 0;

            for (TareaPlanTrabajo t : tareas) {
                totalTareas++;
                if (t.getEstado() == TareaPlanTrabajo.EstadoTarea.FINALIZADO) {
                    completadas++; tareasCompletadas++;
                    if (t.getFechaCompletada() != null && !t.getFechaCompletada().toLocalDate().isAfter(t.getFechaLimite())) {
                        aTiempo++; tareasATiempo++;
                    } else { tarde++; tareasTarde++; }
                } else if (t.isVencida()) {
                    vencidas++; tarde++; tareasTarde++;
                } else if (t.getEstado() == TareaPlanTrabajo.EstadoTarea.PENDIENTE) {
                    pendientes++;
                } else {
                    // En ejecución, en revisión o en corrección: la tarea sigue en curso
                    enProgreso++;
                }
                if (t.getCalificacion() != null && t.getEstado() == TareaPlanTrabajo.EstadoTarea.FINALIZADO) {
                    sumaNotas += t.getCalificacion(); conNota++;
                    sumaCalificaciones += t.getCalificacion(); tareasConCalificacion++;
                }
            }

            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("miembroId", miembro == null ? null : miembro.getId());
            rm.put("nombre", miembro == null ? "Sin responsable" : miembro.getUsuario().getNombre());
            rm.put("email", miembro == null ? null : miembro.getUsuario().getEmail());
            rm.put("rol", miembro == null ? "—" : miembro.getRol().name());
            rm.put("rolUsuario", miembro == null || miembro.getUsuario().getRoles().isEmpty() ? "—"
                    : miembro.getUsuario().getRoles().iterator().next().getNombre().replace("ROLE_", ""));
            rm.put("totalTareas", tareas.size());
            rm.put("completadas", completadas);
            rm.put("enProgreso", enProgreso);
            rm.put("pendientes", pendientes);
            rm.put("vencidas", vencidas);
            rm.put("tasaCumplimiento", tareas.isEmpty() ? 0 : Math.round((double) completadas / tareas.size() * 100.0));
            rm.put("promedioCalificacion", conNota == 0 ? null : Math.round(sumaNotas / conNota * 10.0) / 10.0);
            rm.put("tareasATiempo", aTiempo);
            rm.put("tareasTarde", tarde);
            rendimientoMiembros.add(rm);
        }

        dashboard.put("totalTareas", totalTareas);
        dashboard.put("tareasCompletadas", tareasCompletadas);
        dashboard.put("tasaCumplimientoGlobal", totalTareas == 0 ? 0 : Math.round((double) tareasCompletadas / totalTareas * 100.0));
        dashboard.put("promedioGeneral", tareasConCalificacion == 0 ? null : Math.round(sumaCalificaciones / tareasConCalificacion * 10.0) / 10.0);
        dashboard.put("tareasATiempo", tareasATiempo);
        dashboard.put("tareasTarde", tareasTarde);
        dashboard.put("tasaEficiencia", totalTareas == 0 ? 0 : Math.round((double) tareasATiempo / totalTareas * 100.0));
        dashboard.put("miembros", rendimientoMiembros);
        return dashboard;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> listarUsuariosDisponibles(Long direccionId, Long planTrabajoId) {
        List<Long> idsMiembros = miembroRepository.findByPlanTrabajoIdOrderByFechaAsignacionDesc(planTrabajoId)
                .stream().map(m -> m.getUsuario().getId()).toList();
        return usuarioRepository.findActivosByDireccionId(direccionId).stream()
                .filter(u -> !idsMiembros.contains(u.getId())).toList();
    }

    private Direccion obtenerDireccion(Long direccionId) {
        return direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
    }
}
