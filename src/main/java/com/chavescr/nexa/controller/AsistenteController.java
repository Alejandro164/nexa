package com.chavescr.nexa.controller;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.dto.ConsultaEnCursoAsistente;
import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.CupoAsistente;
import com.chavescr.nexa.dto.MensajeAsistente;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.AsistenteConfiguracionService;
import com.chavescr.nexa.service.AsistenteFormato;
import com.chavescr.nexa.service.AsistenteService;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Chat de Inicio. La conversación vive en la sesión, una por dirección. El alcance es el rol real.
 */
@Controller
@RequestMapping("/inicio/chat")
public class AsistenteController {

    static final String SESSION_HISTORIAL = "SESSION_ASISTENTE_HISTORIAL_";
    private static final String SESSION_CUPO = "SESSION_ASISTENTE_CUPO_";
    private static final String SESSION_EN_CURSO = "SESSION_ASISTENTE_EN_CURSO";
    private static final int MAX_HISTORIAL_SESION = 60;
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private AsistenteService asistenteService;

    @Autowired
    private AsistenteConfiguracionService configuracionService;

    @SuppressWarnings("rawtypes")
    @Autowired(required = false)
    private SessionRepository sessionRepository;

    public record MensajeVista(boolean delUsuario, boolean error, String texto, String html, String hora) {
    }

    @GetMapping
    public String chat(Model model, HttpSession session) {
        preparar(model, session);
        return "inicio/chat :: panel";
    }

    @PostMapping("/mensaje")
    public String mensaje(@RequestParam(required = false) String pregunta,
            @AuthenticationPrincipal CustomUserDetails usuario, Model model, HttpSession session) {
        String texto = pregunta == null ? "" : pregunta.trim();
        Long direccionId = direccionActual(session);
        List<MensajeAsistente> historial = direccionId == null ? new ArrayList<>() : historial(session, direccionId);
        ContextoAsistente contexto = usuario == null ? null : contexto(usuario, session, direccionId);
        if (contexto != null) {
            CupoAsistente cupo = cupo(session, direccionId);
            ConsultaEnCursoAsistente enCurso = enCurso(session);
            MensajeAsistente respuesta;
            try {
                respuesta = asistenteService.responder(contexto, historial, texto, cupo, enCurso);
            } finally {
                // Re-guardar en sesión para que Spring Session (Redis en prod) persista los cambios y libere el bloqueo.
                guardarCupo(session, direccionId, cupo);
                session.setAttribute(SESSION_EN_CURSO, enCurso);
            }
            if (!texto.isEmpty()) {
                historial.add(MensajeAsistente.delUsuario(texto));
            }
            historial.add(respuesta);
            if (direccionId != null) {
                guardar(session, direccionId, historial);
            }
        }
        preparar(model, session);
        return "inicio/chat :: mensajes";
    }

    /**
     * Streaming SSE en tiempo real: emite eventos {@code estado}, {@code delta} y {@code fin}.
     * Corre en el hilo del servlet para mantener Open-in-View abierto en las consultas JPA, y sincroniza
     * explícitamente con {@link SessionRepository} al finalizar para garantizar persistencia en Redis (prod).
     */
    @PostMapping(value = "/stream", produces = "text/event-stream;charset=UTF-8")
    public void stream(@RequestParam(required = false) String pregunta,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session,
            HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");

        String texto = pregunta == null ? "" : pregunta.trim();
        Long direccionId = direccionActual(session);
        List<MensajeAsistente> historial = direccionId == null ? new ArrayList<>() : historial(session, direccionId);
        ContextoAsistente contexto = usuario == null ? null : contexto(usuario, session, direccionId);
        PrintWriter writer = response.getWriter();

        if (contexto == null) {
            escribirEvento(writer, response, "fin", Map.of(
                    "texto", "Tu sesión no está activa. Recarga la página.",
                    "html", "<p>Tu sesión no está activa. Recarga la página.</p>",
                    "hora", "",
                    "error", true));
            return;
        }

        CupoAsistente cupo = cupo(session, direccionId);
        ConsultaEnCursoAsistente enCurso = enCurso(session);
        AtomicBoolean cancelado = new AtomicBoolean(false);
        MensajeAsistente respuesta = null;
        boolean guardarHistorial = false;

        try {
            AsistenteService.EscuchaStream escucha = new AsistenteService.EscuchaStream() {
                @Override
                public void estado(String mensaje) {
                    if (cancelado.get()) {
                        return;
                    }
                    if (!escribirEventoSeguro(writer, response, "estado", Map.of("texto", mensaje))) {
                        cancelado.set(true);
                        Thread.currentThread().interrupt();
                    }
                }

                @Override
                public void fragmento(String trozo) {
                    if (cancelado.get()) {
                        return;
                    }
                    if (!escribirEventoSeguro(writer, response, "delta", Map.of("texto", trozo))) {
                        cancelado.set(true);
                        Thread.currentThread().interrupt();
                    }
                }
            };

            respuesta = asistenteService.responder(contexto, historial, texto, cupo, enCurso, escucha);
            if (!cancelado.get() && !Thread.currentThread().isInterrupted()) {
                if (!texto.isEmpty()) {
                    historial.add(MensajeAsistente.delUsuario(texto));
                }
                historial.add(respuesta);
                guardarHistorial = direccionId != null;

                String html = respuesta.error()
                        ? AsistenteFormato.renderizarHtml(respuesta.texto(), Set.of())
                        : AsistenteFormato.renderizarHtml(respuesta.texto(), contexto.roles());
                String hora = respuesta.fecha() == null ? "" : respuesta.fecha().format(HORA_FMT);
                Map<String, Object> fin = new LinkedHashMap<>();
                fin.put("texto", respuesta.texto());
                fin.put("html", html);
                fin.put("hora", hora);
                fin.put("error", respuesta.error());
                escribirEventoSeguro(writer, response, "fin", fin);
            }
        } finally {
            // Limpiar bandera de interrupción antes de persistir en sesión/Redis.
            Thread.interrupted();
            List<MensajeAsistente> acotado = guardarHistorial ? acotar(historial) : null;
            persistirSesion(session, direccionId, acotado, cupo, enCurso);
        }
    }

    @PostMapping("/nueva")
    public String nueva(Model model, HttpSession session) {
        Long direccionId = direccionActual(session);
        if (direccionId != null) {
            session.removeAttribute(SESSION_HISTORIAL + direccionId);
            session.removeAttribute("SESSION_ASISTENTE_CONVERSACION_" + direccionId);
        }
        preparar(model, session);
        return "inicio/chat :: mensajes";
    }

    /** Lo llama también el inicio, para pintar el panel con el historial sin un segundo request. */
    public void preparar(Model model, HttpSession session) {
        Long direccionId = direccionActual(session);
        boolean disponible = configuracionService.estaDisponible();
        Set<String> roles = rolesActuales();
        List<MensajeAsistente> mensajes = direccionId == null ? List.of() : historial(session, direccionId);
        List<MensajeVista> vista = new ArrayList<>(mensajes.size());
        for (MensajeAsistente m : mensajes) {
            String hora = m.fecha() == null ? "" : m.fecha().format(HORA_FMT);
            String html = m.isDelUsuario()
                    ? ""
                    : AsistenteFormato.renderizarHtml(m.texto(), m.error() ? Set.of() : roles);
            vista.add(new MensajeVista(m.isDelUsuario(), m.error(), m.texto(), html, hora));
        }
        model.addAttribute("asistenteDisponible", disponible);
        model.addAttribute("asistenteSinDireccion", direccionId == null);
        model.addAttribute("asistenteMotivo", direccionId == null
                ? "Elige una dirección para consultar sus datos."
                : configuracionService.motivoNoDisponible());
        model.addAttribute("mensajesAsistente", vista);
        model.addAttribute("asistenteRutasJson", jsonSeguro(AsistenteFormato.rutasPermitidas(roles).keySet()));
    }

    @SuppressWarnings("unchecked")
    private void persistirSesion(HttpSession session, Long direccionId, List<MensajeAsistente> historialAcotado,
            CupoAsistente cupo, ConsultaEnCursoAsistente enCurso) {
        String claveHistorial = direccionId == null ? null : SESSION_HISTORIAL + direccionId;
        String claveCupo = direccionId == null ? null : claveCupo(session, direccionId);
        try {
            if (claveHistorial != null && historialAcotado != null) {
                session.setAttribute(claveHistorial, new ArrayList<>(historialAcotado));
            }
            if (claveCupo != null && cupo != null) {
                session.setAttribute(claveCupo, cupo);
            }
            if (enCurso != null) {
                session.setAttribute(SESSION_EN_CURSO, enCurso);
            }
        } catch (IllegalStateException ignored) {
            // Sesión invalidada durante el stream.
        }
        if (sessionRepository != null) {
            try {
                Session redisSession = sessionRepository.findById(session.getId());
                if (redisSession != null) {
                    if (claveHistorial != null && historialAcotado != null) {
                        redisSession.setAttribute(claveHistorial, new ArrayList<>(historialAcotado));
                    }
                    if (claveCupo != null && cupo != null) {
                        redisSession.setAttribute(claveCupo, cupo);
                    }
                    if (enCurso != null) {
                        redisSession.setAttribute(SESSION_EN_CURSO, enCurso);
                    }
                    sessionRepository.save(redisSession);
                }
            } catch (Exception ignored) {
                // Si la sesión expiró en Redis, no interrumpir el cierre del stream.
            }
        }
    }

    private static boolean escribirEventoSeguro(PrintWriter writer, HttpServletResponse response, String evento,
            Object payload) {
        try {
            escribirEvento(writer, response, evento, payload);
            return !writer.checkError();
        } catch (IOException e) {
            return false;
        }
    }

    private static void escribirEvento(PrintWriter writer, HttpServletResponse response, String evento, Object payload)
            throws IOException {
        writer.write("event: " + evento + "\n");
        writer.write("data: " + JSON.writeValueAsString(payload) + "\n\n");
        writer.flush();
        response.flushBuffer();
    }

    private static String jsonSeguro(Object valor) {
        try {
            return JSON.writeValueAsString(valor);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static Set<String> rolesActuales() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return Set.of();
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    private static ContextoAsistente contexto(CustomUserDetails usuario, HttpSession session, Long direccionId) {
        return new ContextoAsistente(direccionId, (String) session.getAttribute("SESSION_DIRECCION_NOMBRE"),
                usuario.getId(), usuario.getNombre(), usuario.getRoles());
    }

    @SuppressWarnings("unchecked")
    private static List<MensajeAsistente> historial(HttpSession session, Long direccionId) {
        Object guardado = session.getAttribute(SESSION_HISTORIAL + direccionId);
        return guardado instanceof List<?> lista ? new ArrayList<>((List<MensajeAsistente>) lista) : new ArrayList<>();
    }

    private static List<MensajeAsistente> acotar(List<MensajeAsistente> historial) {
        return historial.size() > MAX_HISTORIAL_SESION
                ? new ArrayList<>(historial.subList(historial.size() - MAX_HISTORIAL_SESION, historial.size()))
                : new ArrayList<>(historial);
    }

    private static void guardar(HttpSession session, Long direccionId, List<MensajeAsistente> historial) {
        session.setAttribute(SESSION_HISTORIAL + direccionId, acotar(historial));
    }

    private static CupoAsistente cupo(HttpSession session, Long direccionId) {
        if (direccionId == null) {
            return new CupoAsistente();
        }
        String clave = claveCupo(session, direccionId);
        Object guardado = session.getAttribute(clave);
        CupoAsistente cupo = guardado instanceof CupoAsistente existente ? existente : new CupoAsistente();
        session.setAttribute(clave, cupo);
        return cupo;
    }

    private static void guardarCupo(HttpSession session, Long direccionId, CupoAsistente cupo) {
        if (direccionId != null && cupo != null) {
            session.setAttribute(claveCupo(session, direccionId), cupo);
        }
    }

    private static String claveCupo(HttpSession session, Long direccionId) {
        Object usuario = session.getAttribute("SESSION_USUARIO_ID");
        return SESSION_CUPO + usuario + "_" + direccionId;
    }

    private static ConsultaEnCursoAsistente enCurso(HttpSession session) {
        Object guardado = session.getAttribute(SESSION_EN_CURSO);
        ConsultaEnCursoAsistente enCurso = guardado instanceof ConsultaEnCursoAsistente existente
                ? existente
                : new ConsultaEnCursoAsistente();
        session.setAttribute(SESSION_EN_CURSO, enCurso);
        return enCurso;
    }

    private static Long direccionActual(HttpSession session) {
        Object actual = session.getAttribute("SESSION_DIRECCION_ID");
        return actual instanceof Long id ? id : null;
    }
}
