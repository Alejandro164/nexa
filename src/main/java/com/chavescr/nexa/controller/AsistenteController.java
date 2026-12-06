package com.chavescr.nexa.controller;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.chavescr.nexa.service.AsistenteHistorialService;
import com.chavescr.nexa.service.AsistenteHistorialService.ContextoDia;
import com.chavescr.nexa.service.AsistenteHistorialService.MensajePersistido;
import com.chavescr.nexa.service.AsistenteHistorialService.PaginaMensajes;
import com.chavescr.nexa.service.AsistenteService;
import com.chavescr.nexa.service.DashboardService;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Chat de Inicio. Las conversaciones se persisten por usuario, dirección y día en BD (una
 * conversación diaria nueva con resumen silencioso del día anterior para el modelo, mostrada al
 * usuario en un solo scroll continuo con paginación de 10 mensajes anteriores).
 */
@Controller
@RequestMapping("/inicio/chat")
public class AsistenteController {

    private static final String SESSION_CUPO = "SESSION_ASISTENTE_CUPO_";
    private static final String SESSION_EN_CURSO = "SESSION_ASISTENTE_EN_CURSO";
    private static final Locale ES_CR = Locale.forLanguageTag("es-CR");
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FECHA_MISMO_ANIO = DateTimeFormatter.ofPattern("d 'de' MMMM", ES_CR);
    private static final DateTimeFormatter FECHA_OTRO_ANIO = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", ES_CR);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private AsistenteService asistenteService;

    @Autowired
    private AsistenteConfiguracionService configuracionService;

    @Autowired
    private AsistenteHistorialService historialService;

    @SuppressWarnings("rawtypes")
    @Autowired(required = false)
    private SessionRepository sessionRepository;

    public record MensajeVista(Long id, boolean delUsuario, boolean error, String texto, String html, String hora,
            String fechaIso, String fechaEtiqueta, boolean mostrarFecha) {
    }

    @GetMapping
    public String chat(Model model, HttpSession session) {
        preparar(model, session);
        return "inicio/chat :: panel";
    }

    /** Devuelve un lote de hasta 10 mensajes anteriores a {@code antesDeId} para prepender al scroll. */
    @GetMapping("/anteriores")
    public String anteriores(@RequestParam Long antesDeId,
            @AuthenticationPrincipal CustomUserDetails usuario, Model model, HttpSession session) {
        Long direccionId = direccionActual(session);
        Set<String> roles = usuario == null ? Set.of() : usuario.getRoles();
        PaginaMensajes pagina = (usuario != null && direccionId != null)
                ? historialService.cargarAnteriores(usuario.getId(), direccionId, antesDeId)
                : PaginaMensajes.vacia();
        List<MensajeVista> vista = construirVista(pagina.mensajes(), roles);
        String ultimaFecha = vista.isEmpty() ? "" : vista.get(vista.size() - 1).fechaIso();
        model.addAttribute("mensajesAnteriores", vista);
        model.addAttribute("asistenteHayMas", pagina.hayMas());
        model.addAttribute("asistenteMasAntiguoId", pagina.masAntiguoId());
        model.addAttribute("asistenteUltimaFechaLote", ultimaFecha);
        return "inicio/chat :: lote-anteriores";
    }

    @PostMapping("/mensaje")
    public String mensaje(@RequestParam(required = false) String pregunta,
            @AuthenticationPrincipal CustomUserDetails usuario, Model model, HttpSession session) {
        String texto = pregunta == null ? "" : pregunta.trim();
        Long direccionId = direccionActual(session);
        ContextoAsistente contexto = usuario == null ? null : contexto(usuario, session, direccionId);
        if (contexto != null) {
            CupoAsistente cupo = cupo(session, direccionId);
            ConsultaEnCursoAsistente enCurso = enCurso(session);
            ContextoDia contextoDia = direccionId == null
                    ? null
                    : historialService.prepararContextoDia(usuario.getId(), direccionId);
            String resumenDiaAnterior = resolverResumenSilencioso(contexto, contextoDia);
            List<MensajeAsistente> historialHoy = contextoDia == null ? List.of() : contextoDia.historialHoy();
            MensajeAsistente respuesta;
            try {
                respuesta = asistenteService.responder(contexto, historialHoy, resumenDiaAnterior, texto,
                        cupo, enCurso, null);
            } finally {
                guardarCupo(session, direccionId, cupo);
                session.setAttribute(SESSION_EN_CURSO, enCurso);
            }
            if (contextoDia != null && !respuesta.error() && !texto.isEmpty()) {
                historialService.registrarIntercambio(contextoDia.conversacionId(), texto, respuesta);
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

            ContextoDia contextoDia = direccionId == null
                    ? null
                    : historialService.prepararContextoDia(usuario.getId(), direccionId);
            String resumenDiaAnterior = resolverResumenSilencioso(contexto, contextoDia);
            List<MensajeAsistente> historialHoy = contextoDia == null ? List.of() : contextoDia.historialHoy();

            MensajeAsistente respuesta = asistenteService.responder(contexto, historialHoy, resumenDiaAnterior,
                    texto, cupo, enCurso, escucha);
            if (!cancelado.get() && !Thread.currentThread().isInterrupted()) {
                if (contextoDia != null && !respuesta.error() && !texto.isEmpty()) {
                    historialService.registrarIntercambio(contextoDia.conversacionId(), texto, respuesta);
                }

                String html = respuesta.error()
                        ? AsistenteFormato.renderizarHtml(respuesta.texto(), Set.of())
                        : AsistenteFormato.renderizarHtml(respuesta.texto(), contexto.roles());
                String hora = respuesta.fecha() == null ? "" : respuesta.fecha().format(HORA_FMT);
                Map<String, Object> fin = new LinkedHashMap<>();
                fin.put("texto", respuesta.texto());
                fin.put("html", html);
                fin.put("hora", hora);
                fin.put("fechaIso", LocalDate.now(DashboardService.ZONA).toString());
                fin.put("error", respuesta.error());
                escribirEventoSeguro(writer, response, "fin", fin);
            }
        } finally {
            Thread.interrupted();
            persistirSesion(session, direccionId, cupo, enCurso);
        }
    }

    /** Lo llama también el inicio, para pintar el panel con el historial sin un segundo request. */
    public void preparar(Model model, HttpSession session) {
        Long direccionId = direccionActual(session);
        Long usuarioId = usuarioActualId(session);
        boolean disponible = configuracionService.estaDisponible();
        Set<String> roles = rolesActuales();

        PaginaMensajes pagina = (usuarioId != null && direccionId != null)
                ? historialService.cargarPaginaInicial(usuarioId, direccionId)
                : PaginaMensajes.vacia();
        List<MensajeVista> vista = construirVista(pagina.mensajes(), roles);

        model.addAttribute("asistenteDisponible", disponible);
        model.addAttribute("asistenteSinDireccion", direccionId == null);
        model.addAttribute("asistenteMotivo", direccionId == null
                ? "Elige una dirección para consultar sus datos."
                : configuracionService.motivoNoDisponible());
        model.addAttribute("mensajesAsistente", vista);
        model.addAttribute("asistenteHayMas", pagina.hayMas());
        model.addAttribute("asistenteMasAntiguoId", pagina.masAntiguoId());
        model.addAttribute("asistenteFechaHoy", LocalDate.now(DashboardService.ZONA).toString());
        model.addAttribute("asistenteRutasJson", jsonSeguro(AsistenteFormato.rutasPermitidas(roles).keySet()));
    }

    private String resolverResumenSilencioso(ContextoAsistente contexto, ContextoDia contextoDia) {
        if (contextoDia == null) {
            return null;
        }
        if (!contextoDia.requiereResumen()) {
            return contextoDia.resumenDiaAnterior();
        }
        String resumen = asistenteService.resumirDiaAnterior(contexto, contextoDia.mensajesDiaAnterior());
        if (resumen != null) {
            historialService.guardarResumenDiaAnterior(contextoDia.conversacionId(), resumen);
        }
        return resumen;
    }

    private static List<MensajeVista> construirVista(List<MensajePersistido> mensajes, Set<String> roles) {
        List<MensajeVista> vista = new ArrayList<>(mensajes.size());
        LocalDate hoy = LocalDate.now(DashboardService.ZONA);
        LocalDate fechaAnterior = null;
        for (MensajePersistido item : mensajes) {
            MensajeAsistente m = item.mensaje();
            LocalDate fechaConv = item.fechaConversacion() != null ? item.fechaConversacion() : hoy;
            boolean mostrarFecha = !fechaConv.equals(fechaAnterior);
            fechaAnterior = fechaConv;
            String hora = m.fecha() == null ? "" : m.fecha().format(HORA_FMT);
            String html = m.isDelUsuario()
                    ? ""
                    : AsistenteFormato.renderizarHtml(m.texto(), m.error() ? Set.of() : roles);
            vista.add(new MensajeVista(item.id(), m.isDelUsuario(), m.error(), m.texto(), html, hora,
                    fechaConv.toString(), etiquetaFecha(fechaConv, hoy), mostrarFecha));
        }
        return vista;
    }

    private static String etiquetaFecha(LocalDate fecha, LocalDate hoy) {
        if (fecha.equals(hoy)) {
            return "Hoy";
        }
        if (fecha.equals(hoy.minusDays(1))) {
            return "Ayer";
        }
        if (fecha.getYear() == hoy.getYear()) {
            return fecha.format(FECHA_MISMO_ANIO);
        }
        return fecha.format(FECHA_OTRO_ANIO);
    }

    @SuppressWarnings("unchecked")
    private void persistirSesion(HttpSession session, Long direccionId, CupoAsistente cupo,
            ConsultaEnCursoAsistente enCurso) {
        String claveCupo = direccionId == null ? null : claveCupo(session, direccionId);
        try {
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

    private static Long usuarioActualId(HttpSession session) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails usuario) {
            return usuario.getId();
        }
        Object actual = session.getAttribute("SESSION_USUARIO_ID");
        return actual instanceof Long id ? id : null;
    }

    private static ContextoAsistente contexto(CustomUserDetails usuario, HttpSession session, Long direccionId) {
        return new ContextoAsistente(direccionId, (String) session.getAttribute("SESSION_DIRECCION_NOMBRE"),
                usuario.getId(), usuario.getNombre(), usuario.getRoles());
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
