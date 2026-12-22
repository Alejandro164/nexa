package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.MiembroPlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.MiembroPlanTrabajoRepository;
import com.chavescr.nexa.repository.TareaPlanTrabajoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class ParticipacionService {

    private final UsuarioRepository usuarioRepository;
    private final MiembroPlanTrabajoRepository miembroPlanTrabajoRepository;
    private final TareaPlanTrabajoRepository tareaPlanTrabajoRepository;

    public ParticipacionService(UsuarioRepository usuarioRepository,
                                MiembroPlanTrabajoRepository miembroPlanTrabajoRepository,
                                TareaPlanTrabajoRepository tareaPlanTrabajoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.miembroPlanTrabajoRepository = miembroPlanTrabajoRepository;
        this.tareaPlanTrabajoRepository = tareaPlanTrabajoRepository;
    }

    public List<Map<String, Object>> listarParticipantes(Long direccionId, String filtro,
                                                          String rol, String estado) {
        List<Usuario> usuarios = usuarioRepository.findActivosByDireccionId(direccionId);
        if (filtro != null && !filtro.isBlank()) {
            String f = filtro.toLowerCase();
            usuarios = usuarios.stream()
                    .filter(u -> u.getNombre().toLowerCase().contains(f)
                            || (u.getEmail() != null && u.getEmail().toLowerCase().contains(f)))
                    .toList();
        }
        if (rol != null && !rol.isBlank()) {
            usuarios = usuarios.stream()
                    .filter(u -> u.getRoles().stream().anyMatch(r -> r.getNombre().equalsIgnoreCase(rol)))
                    .toList();
        }
        if (usuarios.isEmpty()) return List.of();
        List<Long> ids = usuarios.stream().map(Usuario::getId).toList();
        var planes = miembroPlanTrabajoRepository.findByPlanTrabajoDireccionIdAndUsuarioIdIn(direccionId, ids)
                .stream().collect(Collectors.groupingBy(m -> m.getUsuario().getId(), Collectors.counting()));
        var tareas = tareaPlanTrabajoRepository.asignadas(direccionId, ids).stream()
                .collect(Collectors.groupingBy(t -> t.getResponsable().getId()));
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Usuario u : usuarios) {
            resultado.add(calcularStatsUsuario(u, planes.getOrDefault(u.getId(), 0L), tareas.getOrDefault(u.getId(), List.of())));
        }
        if (estado != null && !estado.isBlank()) {
            if ("alto".equalsIgnoreCase(estado)) {
                resultado = resultado.stream().filter(m -> toDouble(m.get("tasaCumplimiento")) >= 70).toList();
            } else if ("medio".equalsIgnoreCase(estado)) {
                resultado = resultado.stream().filter(m -> {
                    double t = toDouble(m.get("tasaCumplimiento"));
                    return t >= 40 && t < 70;
                }).toList();
            } else if ("bajo".equalsIgnoreCase(estado)) {
                resultado = resultado.stream().filter(m -> toDouble(m.get("tasaCumplimiento")) < 40).toList();
            }
        }
        return resultado;
    }

    public Map<String, Object> obtenerDetalle(Long direccionId, Long usuarioId) {
        Usuario usuario = usuarioRepository.findActivoByIdAndDireccionId(usuarioId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        List<MiembroPlanTrabajo> membresias = miembroPlanTrabajoRepository
                .findByPlanTrabajoDireccionIdAndUsuarioIdIn(direccionId, List.of(usuarioId));
        List<TareaPlanTrabajo> todasTareas = tareaPlanTrabajoRepository.asignadas(direccionId, List.of(usuarioId));
        Map<String, Object> detalle = calcularStatsUsuario(usuario, membresias.size(), todasTareas);

        List<Map<String, Object>> tareasList = todasTareas.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("titulo", t.getTitulo());
            m.put("estado", t.getEstado().getEtiqueta());
            m.put("finalizada", t.getEstado().isCerrado());
            m.put("vencida", t.isVencida());
            m.put("pendiente", t.getEstado() == TareaPlanTrabajo.EstadoTarea.PENDIENTE);
            m.put("fechaLimite", t.getFechaLimite());
            m.put("calificacion", t.getCalificacion());
            m.put("planTrabajo", t.getPlanTrabajo() == null ? "Independiente" : t.getPlanTrabajo().getNombre());
            m.put("fechaCompletada", t.getFechaCompletada());
            return m;
        }).toList();

        List<Map<String, Object>> planesTrabajo = membresias.stream().map(mp -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", mp.getPlanTrabajo().getId());
            m.put("nombre", mp.getPlanTrabajo().getNombre());
            m.put("rol", mp.getRol().name());
            m.put("fechaAsignacion", mp.getFechaAsignacion());
            return m;
        }).toList();

        List<Map<String, Object>> historial = todasTareas.stream()
                .filter(t -> t.getFechaCompletada() != null || t.getCalificacion() != null)
                .map(t -> {
                    Map<String, Object> h = new LinkedHashMap<>();
                    h.put("tipo", t.getPlanTrabajo() == null ? "Tarea independiente" : "Tarea de plan de trabajo");
                    h.put("titulo", t.getTitulo());
                    h.put("detalle", t.getEstado() == TareaPlanTrabajo.EstadoTarea.FINALIZADO
                            ? "Completada" : "Calificada: " + t.getCalificacion());
                    h.put("fecha", t.getFechaCompletada() != null ? t.getFechaCompletada() : t.getFechaAsignacion());
                    return h;
                })
                .sorted(Comparator.<Map<String, Object>, java.time.LocalDateTime>comparing(
                        m -> (java.time.LocalDateTime) m.get("fecha"),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(10).toList();

        detalle.put("tareas", tareasList);
        detalle.put("planesTrabajo", planesTrabajo);
        detalle.put("historial", historial);
        return detalle;
    }

    private Map<String, Object> calcularStatsUsuario(Usuario u, long planes, List<TareaPlanTrabajo> tareas) {
        int totalTareas = tareas.size();
        int completadas = 0;
        double sumaNotas = 0;
        int conNota = 0;
        for (TareaPlanTrabajo t : tareas) {
            if (!t.getEstado().isCerrado()) continue;
            completadas++;
            if (t.getCalificacion() != null) {
                sumaNotas += t.getCalificacion();
                conNota++;
            }
        }

        String rol = u.getRoles().stream().findFirst()
                .map(r -> r.getNombre().replace("ROLE_", "")).orElse("Sin rol");

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("usuarioId", u.getId());
        stats.put("nombre", u.getNombre());
        stats.put("email", u.getEmail());
        stats.put("rol", rol);
        stats.put("activo", u.getActivo());
        stats.put("totalTareas", totalTareas);
        stats.put("completadas", completadas);
        stats.put("tasaCumplimiento", totalTareas == 0 ? 0
                : Math.round((double) completadas / totalTareas * 100.0));
        stats.put("promedioCalificacion", conNota == 0 ? null
                : Math.round(sumaNotas / conNota * 10.0) / 10.0);
        stats.put("planesTrabajoCount", planes);
        return stats;
    }

    private double toDouble(Object val) {
        if (val instanceof Number n) return n.doubleValue();
        return 0;
    }
}
