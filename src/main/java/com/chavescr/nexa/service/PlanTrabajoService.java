package com.chavescr.nexa.service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.FormularioPlanTrabajo;
import com.chavescr.nexa.entity.MiembroPlanTrabajo;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo.EstadoTarea;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MiembroPlanTrabajoRepository;
import com.chavescr.nexa.repository.PlanTrabajoRepository;
import com.chavescr.nexa.repository.TareaPlanTrabajoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional(rollbackFor = Exception.class)
public class PlanTrabajoService {

    private static final List<String> ROLES_PERSONAL = List.of("ROLE_ADMIN", "ROLE_DIRECTOR", "ROLE_DOCENTE");

    private final PlanTrabajoRepository planTrabajoRepository;
    private final MiembroPlanTrabajoRepository miembroRepository;
    private final TareaPlanTrabajoRepository tareaRepository;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;

    public PlanTrabajoService(PlanTrabajoRepository planTrabajoRepository,
            MiembroPlanTrabajoRepository miembroRepository, TareaPlanTrabajoRepository tareaRepository,
            DireccionRepository direccionRepository, UsuarioRepository usuarioRepository) {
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
    public List<Usuario> listarPersonalActivo(Long direccionId) {
        return usuarioRepository.findActivosByDireccionIdAndRolIn(direccionId, ROLES_PERSONAL);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<TareaPlanTrabajo> tareasDelPlan(Long direccionId, Long planId) {
        return tareaRepository.findByDireccionIdAndPlanTrabajoIdOrderById(direccionId, planId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<TareaPlanTrabajo> misTareas(Long direccionId, Long usuarioId) {
        return tareaRepository.asignadas(direccionId, usuarioId);
    }

    public void cambiarEstadoTarea(Long direccionId, Long usuarioId, Long tareaId, EstadoTarea estado) {
        TareaPlanTrabajo tarea = tareaRepository.findByIdAndDireccionId(tareaId, direccionId)
                .filter(t -> t.getResponsable() != null && usuarioId.equals(t.getResponsable().getId()))
                .orElseThrow(() -> new IllegalArgumentException("La tarea ya no está asignada a tu usuario"));
        if (estado == null) throw new IllegalArgumentException("Selecciona un estado");
        tarea.setEstado(estado);
    }

    public PlanTrabajo guardarPlanTrabajo(Long direccionId, FormularioPlanTrabajo datos) {
        if (datos.nombre() == null || datos.nombre().isBlank() || datos.nombre().length() > 150) {
            throw new IllegalArgumentException("Escribe un nombre de hasta 150 caracteres");
        }
        if (datos.descripcion() != null && datos.descripcion().length() > 800) {
            throw new IllegalArgumentException("La descripción del plan admite hasta 800 caracteres");
        }
        if (datos.fechaInicio() == null || datos.fechaFin() == null) {
            throw new IllegalArgumentException("Indica las fechas de inicio y fin");
        }
        if (datos.fechaFin().isBefore(datos.fechaInicio())) {
            throw new IllegalArgumentException("La fecha final no puede ser anterior a la fecha inicial");
        }
        PlanTrabajo plan = datos.id() == null ? new PlanTrabajo() : obtenerPlanTrabajo(direccionId, datos.id());
        if (plan.getId() == null) {
            plan.setDireccion(direccionRepository.findById(direccionId)
                    .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada")));
        }
        plan.setNombre(datos.nombre().trim());
        plan.setDescripcion(datos.descripcion() == null ? null : datos.descripcion().trim());
        plan.setFechaInicio(datos.fechaInicio());
        plan.setFechaFin(datos.fechaFin());
        if (datos.estado() != null) plan.setEstado(datos.estado());
        if (plan.getId() == null) planTrabajoRepository.save(plan);

        Map<Long, MiembroPlanTrabajo> miembros = new LinkedHashMap<>();
        for (MiembroPlanTrabajo miembro : plan.getMiembros()) {
            miembros.put(miembro.getUsuario().getId(), miembro);
        }
        Set<Long> seleccion = datos.miembroIds() == null ? Set.of() : new LinkedHashSet<>(datos.miembroIds());
        for (Long id : seleccion) {
            if (!miembros.containsKey(id)) miembros.put(id, nuevoMiembro(plan, id));
        }
        miembros.keySet().retainAll(seleccion);
        sincronizarTareas(plan, datos, miembros);
        // Las tareas quedan reasignadas antes de borrar las membresías anteriores.
        tareaRepository.flush();
        plan.getMiembros().removeIf(m -> !seleccion.contains(m.getUsuario().getId()));
        return plan;
    }

    private void sincronizarTareas(PlanTrabajo plan, FormularioPlanTrabajo datos, Map<Long, MiembroPlanTrabajo> miembros) {
        Map<Long, TareaPlanTrabajo> existentes = tareasDelPlan(plan.getDireccion().getId(), plan.getId()).stream()
                .collect(Collectors.toMap(TareaPlanTrabajo::getId, Function.identity()));
        // Solo se borran las tareas que el usuario quitó explícitamente.
        if (datos.eliminarIds() != null) {
            for (Long id : datos.eliminarIds()) {
                TareaPlanTrabajo tarea = extraerTarea(existentes, id);
                plan.getTareas().remove(tarea);
                tareaRepository.delete(tarea);
            }
        }
        if (datos.tareas() != null) {
            for (FormularioPlanTrabajo.Tarea fila : datos.tareas()) {
                if (fila == null || fila.titulo() == null || fila.titulo().isBlank() || fila.titulo().length() > 200) {
                    throw new IllegalArgumentException("Cada tarea necesita un título de hasta 200 caracteres");
                }
                if (fila.descripcion() != null && fila.descripcion().length() > 1000) {
                    throw new IllegalArgumentException("La descripción de cada tarea admite hasta 1000 caracteres");
                }
                if (fila.estado() == null) throw new IllegalArgumentException("Selecciona el estado de cada tarea");
                if (fila.responsableId() != null && !miembros.containsKey(fila.responsableId())) {
                    throw new IllegalArgumentException("El responsable debe pertenecer al personal asignado al plan");
                }
                TareaPlanTrabajo tarea = fila.id() == null ? new TareaPlanTrabajo() : extraerTarea(existentes, fila.id());
                tarea.setPlanTrabajo(plan);
                tarea.setTitulo(fila.titulo().trim());
                tarea.setDescripcion(fila.descripcion() == null ? null : fila.descripcion().trim());
                tarea.setMiembro(miembros.get(fila.responsableId()));
                tarea.setResponsableIndependiente(null);
                // No sobrescribir el avance del responsable si el editor no tocó el estado.
                if (fila.id() == null || fila.estado() != fila.estadoInicial()) tarea.setEstado(fila.estado());
                if (fila.id() == null) {
                    plan.getTareas().add(tarea);
                    tareaRepository.save(tarea);
                }
            }
        }
        for (TareaPlanTrabajo tarea : existentes.values()) {
            if (tarea.getMiembro() != null && !miembros.containsKey(tarea.getResponsable().getId())) {
                tarea.setMiembro(null);
            }
        }
    }

    private TareaPlanTrabajo extraerTarea(Map<Long, TareaPlanTrabajo> existentes, Long id) {
        TareaPlanTrabajo tarea = existentes.remove(id);
        if (tarea == null) throw new IllegalArgumentException("La tarea ya no está disponible en este plan");
        return tarea;
    }

    public void eliminarPlanTrabajo(Long direccionId, Long id) {
        PlanTrabajo plan = obtenerPlanTrabajo(direccionId, id);
        for (TareaPlanTrabajo tarea : tareasDelPlan(direccionId, id)) {
            tarea.setResponsableIndependiente(tarea.getResponsable());
            tarea.setMiembro(null);
            tarea.setPlanTrabajo(null);
        }
        tareaRepository.flush();
        planTrabajoRepository.delete(plan);
    }

    private MiembroPlanTrabajo nuevoMiembro(PlanTrabajo plan, Long usuarioId) {
        Usuario usuario = usuarioRepository.findActivoByIdAndDireccionId(usuarioId, plan.getDireccion().getId())
                .filter(u -> u.getRoles().stream().anyMatch(r -> ROLES_PERSONAL.contains(r.getNombre())))
                .orElseThrow(() -> new IllegalArgumentException("Selecciona personal activo de esta dirección"));
        return guardarMiembro(plan, usuario);
    }

    private MiembroPlanTrabajo guardarMiembro(PlanTrabajo plan, Usuario usuario) {
        MiembroPlanTrabajo miembro = new MiembroPlanTrabajo();
        miembro.setPlanTrabajo(plan);
        miembro.setUsuario(usuario);
        plan.getMiembros().add(miembro);
        return miembroRepository.save(miembro);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> personalDisponible(PlanTrabajo plan) {
        Set<Long> actuales = plan.getMiembros().stream()
                .map(m -> m.getUsuario().getId()).collect(Collectors.toSet());
        return listarPersonalActivo(plan.getDireccion().getId()).stream()
                .filter(u -> !actuales.contains(u.getId())).toList();
    }

    public void agregarMiembros(Long direccionId, Long planId, List<Long> usuarioIds) {
        PlanTrabajo plan = obtenerPlanTrabajo(direccionId, planId);
        if (usuarioIds == null || usuarioIds.isEmpty()) {
            throw new IllegalArgumentException("Selecciona al menos una persona");
        }
        Set<Long> seleccion = new LinkedHashSet<>(usuarioIds);
        List<Usuario> altas = personalDisponible(plan).stream()
                .filter(u -> seleccion.contains(u.getId())).toList();
        if (altas.size() != seleccion.size()) {
            throw new IllegalArgumentException("La lista de personal cambió. Vuelve a abrir el selector para actualizarla.");
        }
        altas.forEach(usuario -> guardarMiembro(plan, usuario));
    }

    public void eliminarMiembro(Long direccionId, Long planId, Long miembroId) {
        PlanTrabajo plan = obtenerPlanTrabajo(direccionId, planId);
        MiembroPlanTrabajo miembro = plan.getMiembros().stream().filter(m -> miembroId.equals(m.getId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Miembro no encontrado"));
        for (TareaPlanTrabajo tarea : tareasDelPlan(direccionId, planId)) {
            if (tarea.getMiembro() != null && miembroId.equals(tarea.getMiembro().getId())) tarea.setMiembro(null);
        }
        tareaRepository.flush();
        plan.getMiembros().remove(miembro);
    }

    public void toggleActivoPlanTrabajo(Long direccionId, Long id) {
        PlanTrabajo plan = obtenerPlanTrabajo(direccionId, id);
        plan.setActivo(!plan.getActivo());
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<PlanTrabajo> buscarPlanesTrabajo(Long direccionId, String filtro) {
        return listarPlanesTrabajo(direccionId).stream()
                .filter(p -> p.getNombre().toLowerCase().contains(filtro.toLowerCase())).toList();
    }

    public record AvanceMiembro(MiembroPlanTrabajo miembro, int total, long finalizadas) {}

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<AvanceMiembro> avance(PlanTrabajo plan, List<TareaPlanTrabajo> tareas) {
        var porMiembro = tareas.stream().filter(t -> t.getMiembro() != null)
                .collect(Collectors.groupingBy(t -> t.getMiembro().getId()));
        return plan.getMiembros().stream().map(m -> {
            var asignadas = porMiembro.getOrDefault(m.getId(), List.of());
            long finalizadas = asignadas.stream().filter(t -> t.getEstado() == EstadoTarea.FINALIZADO).count();
            return new AvanceMiembro(m, asignadas.size(), finalizadas);
        }).toList();
    }
}
