package com.chavescr.nexa.service;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.FormularioReunion;
import com.chavescr.nexa.dto.VistaReunion;
import com.chavescr.nexa.entity.ReunionAgenda;
import com.chavescr.nexa.entity.ReunionAgenda.Estado;
import com.chavescr.nexa.entity.ReunionAgenda.Modalidad;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.ReunionAgendaRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class ReunionAgendaService {

    private static final ZoneId ZONA = ZoneId.of("America/Costa_Rica");
    private static final List<String> PERSONAL = List.of("ROLE_ADMIN", "ROLE_DIRECTOR", "ROLE_DOCENTE");
    private static final String ENLACE = "/agenda?tab=reuniones";

    private final ReunionAgendaRepository reuniones;
    private final UsuarioRepository usuarios;
    private final DireccionRepository direcciones;
    private final NotificacionService notificaciones;

    public ReunionAgendaService(ReunionAgendaRepository reuniones, UsuarioRepository usuarios,
            DireccionRepository direcciones, NotificacionService notificaciones) {
        this.reuniones = reuniones;
        this.usuarios = usuarios;
        this.direcciones = direcciones;
        this.notificaciones = notificaciones;
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<String, List<VistaReunion>> listar(Long direccionId, Long usuarioId) {
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        Map<String, List<VistaReunion>> grupos = reuniones.listar(direccionId, usuarioId).stream()
                .map(r -> new VistaReunion(r, usuarioId, ahora))
                .collect(Collectors.groupingBy(VistaReunion::getBandeja));
        if (grupos.containsKey("historial")) Collections.reverse(grupos.get("historial"));
        return grupos;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<ReunionAgenda> confirmadas(Long direccionId, Long usuarioId, LocalDate desde, LocalDate hasta) {
        return reuniones.confirmadas(direccionId, usuarioId, desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public VistaReunion detalle(Long direccionId, Long usuarioId, Long id) {
        ReunionAgenda reunion = reuniones.buscar(direccionId, usuarioId, id)
                .orElseThrow(() -> new IllegalArgumentException("La reunión no está disponible."));
        return new VistaReunion(reunion, usuarioId, LocalDateTime.now(ZONA));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> estudiantes(Long direccionId, Long usuarioId) {
        Usuario yo = participanteActivo(direccionId, usuarioId);
        return esPersonal(yo) ? usuarios.findActivosByDireccionIdAndRol(direccionId, "ROLE_ESTUDIANTE")
                : usuarios.findEstudiantesActivosDePadreEnDireccion(usuarioId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<String, List<Usuario>> contactos(Long direccionId, Long usuarioId, Long estudianteId) {
        Usuario yo = participanteActivo(direccionId, usuarioId);
        estudiantePermitido(direccionId, yo, estudianteId);
        Map<String, List<Usuario>> grupos = new LinkedHashMap<>();
        if (esPersonal(yo)) {
            List<Usuario> familia = usuarios.findEncargadosActivosEnDireccion(estudianteId, direccionId).stream()
                    .filter(u -> !usuarioId.equals(u.getId()) && !esPersonal(u)).toList();
            if (!familia.isEmpty()) grupos.put("Familia", familia);
        }
        usuarios.findActivosByDireccionIdAndRolIn(direccionId, PERSONAL).stream()
                .filter(u -> !usuarioId.equals(u.getId()))
                .collect(Collectors.groupingBy(u -> tieneRol(u, "ROLE_DOCENTE") ? "Docentes" : "Dirección",
                        LinkedHashMap::new, Collectors.toList()))
                .forEach(grupos::put);
        return grupos;
    }

    @Transactional(rollbackFor = Exception.class)
    public void guardar(Long direccionId, Long usuarioId, FormularioReunion datos) {
        ReunionAgenda actual = null;
        if (datos.id() != null) {
            VistaReunion vista = bloquear(direccionId, usuarioId, datos.id(), datos.revision());
            if (!vista.isEditable()) throw new IllegalArgumentException("No puedes modificar esta reunión.");
            actual = vista.reunion();
            if (!actual.getEstudiante().getId().equals(datos.estudianteId())
                    || !actual.getInvitado().getId().equals(datos.personaId())) {
                throw new IllegalArgumentException("Para cambiar de estudiante o invitado, solicita otra reunión.");
            }
        }
        Usuario yo = participanteActivo(direccionId, usuarioId);
        Usuario estudiante = estudiantePermitido(direccionId, yo, datos.estudianteId());
        if (datos.personaId() == null || usuarioId.equals(datos.personaId())) {
            throw new IllegalArgumentException("Selecciona otra persona para la reunión.");
        }
        Usuario invitado = participanteActivo(direccionId, datos.personaId());
        if (!esPersonal(invitado) && (!esPersonal(yo)
                || !usuarios.existeVinculoPadreEstudiante(invitado.getId(), estudiante.getId()))) {
            throw new IllegalArgumentException("La persona seleccionada no está disponible para este estudiante.");
        }
        if (datos.fecha() == null || datos.horaInicio() == null || datos.horaFin() == null) {
            throw new IllegalArgumentException("Completa la fecha y las horas de la reunión.");
        }
        LocalDateTime inicio = datos.fecha().atTime(datos.horaInicio());
        LocalDateTime fin = datos.fecha().atTime(datos.horaFin());
        if (!inicio.isAfter(LocalDateTime.now(ZONA))) {
            throw new IllegalArgumentException("Selecciona una fecha y hora de inicio futuras.");
        }
        if (!fin.isAfter(inicio)) {
            throw new IllegalArgumentException("La hora de fin debe ser posterior a la hora de inicio.");
        }
        if (datos.modalidad() == null) throw new IllegalArgumentException("Selecciona la modalidad.");
        String ubicacion = datos.modalidad() == Modalidad.VIRTUAL
                ? validarEnlace(datos.enlace()) : obligatorio(datos.lugar(), 200, "lugar");
        String motivo = obligatorio(datos.motivo(), 1000, "motivo");
        if (actual == null) {
            reuniones.save(new ReunionAgenda(direcciones.getReferenceById(direccionId), yo, invitado, estudiante,
                    inicio, fin, datos.modalidad(), ubicacion, motivo));
            notificaciones.crear(invitado, "Tienes una solicitud de reunión por responder en Agenda.", ENLACE);
        } else {
            actual.modificar(inicio, fin, datos.modalidad(), ubicacion, motivo);
            notificaciones.crear(invitado, "Se modificó una reunión. Revisa los cambios y responde en Agenda.", ENLACE);
        }
    }

    private VistaReunion bloquear(Long direccionId, Long usuarioId, Long id, Long revision) {
        ReunionAgenda reunion = reuniones.bloquear(direccionId, usuarioId, id)
                .orElseThrow(() -> new IllegalArgumentException("La reunión no está disponible."));
        if (revision == null || reunion.getRevision() != revision) {
            throw new IllegalArgumentException("La reunión cambió. Vuelve a abrirla para revisar los datos actuales.");
        }
        return new VistaReunion(reunion, usuarioId, LocalDateTime.now(ZONA));
    }

    @Transactional(rollbackFor = Exception.class)
    public String actualizar(Long direccionId, Long usuarioId, Long id, Long revision, String accion, String feedback) {
        VistaReunion vista = bloquear(direccionId, usuarioId, id, revision);
        ReunionAgenda reunion = vista.reunion();
        if (feedback != null) {
            String texto = feedback.strip();
            if (texto.length() > 1000) throw new IllegalArgumentException("El feedback admite hasta 1000 caracteres.");
            reunion.guardarFeedback(usuarioId, texto.isEmpty() ? null : texto);
        }
        switch (accion) {
            case "confirmar", "rechazar" -> {
                if (!vista.isPorResponder()) {
                    throw new IllegalArgumentException("Esta solicitud ya no está pendiente de tu respuesta.");
                }
                boolean acepta = "confirmar".equals(accion);
                reunion.setEstado(acepta ? Estado.CONFIRMADA : Estado.RECHAZADA);
                notificaciones.crear(reunion.getSolicitante(), acepta
                        ? "Tu reunión fue confirmada." : "Tu solicitud de reunión fue rechazada.", ENLACE);
            }
            case "cancelar" -> {
                if (!vista.isCancelable()) throw new IllegalArgumentException("Esta reunión ya no se puede cancelar.");
                reunion.setEstado(Estado.CANCELADA);
                notificaciones.crear(vista.getOtraPersona(), "Se canceló una reunión de tu agenda.", ENLACE);
            }
            case "feedback" -> {
                if (feedback == null) throw new IllegalArgumentException("Falta el campo de feedback.");
            }
            default -> throw new IllegalArgumentException("Acción de reunión no válida.");
        }
        return vista.getBandeja();
    }

    private Usuario participanteActivo(Long direccionId, Long usuarioId) {
        return usuarios.findActivoByIdAndDireccionId(usuarioId, direccionId)
                .filter(u -> esPersonal(u) || tieneRol(u, "ROLE_PADRE"))
                .orElseThrow(() -> new IllegalArgumentException("Participante no disponible en esta dirección."));
    }

    private Usuario estudiantePermitido(Long direccionId, Usuario yo, Long estudianteId) {
        if (estudianteId == null) throw new IllegalArgumentException("Selecciona un estudiante.");
        return usuarios.findEstudianteActivoConNivel(estudianteId, direccionId)
                .filter(e -> esPersonal(yo) || usuarios.existeVinculoPadreEstudiante(yo.getId(), e.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Estudiante no disponible en esta dirección."));
    }

    private boolean esPersonal(Usuario usuario) {
        return usuario.getRoles().stream().anyMatch(r -> PERSONAL.contains(r.getNombre()));
    }

    private boolean tieneRol(Usuario usuario, String rol) {
        return usuario.getRoles().stream().anyMatch(r -> rol.equals(r.getNombre()));
    }

    private String obligatorio(String valor, int limite, String campo) {
        if (valor == null || valor.isBlank()) throw new IllegalArgumentException("Indica el " + campo + ".");
        if (valor.strip().length() > limite) {
            throw new IllegalArgumentException("El " + campo + " admite hasta " + limite + " caracteres.");
        }
        return valor.strip();
    }

    private String validarEnlace(String valor) {
        String enlace = obligatorio(valor, 500, "enlace");
        try {
            URI uri = URI.create(enlace);
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                return enlace;
            }
        } catch (IllegalArgumentException ignorada) {
            // Unificar los errores de sintaxis y de protocolo en el mensaje del formulario.
        }
        throw new IllegalArgumentException("Indica un enlace válido que empiece por https:// o http://.");
    }
}
