package com.chavescr.nexa.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import com.chavescr.nexa.service.AsistenteService;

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

    @Autowired
    private AsistenteService asistenteService;

    @Autowired
    private AsistenteConfiguracionService configuracionService;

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
        model.addAttribute("asistenteDisponible", disponible);
        model.addAttribute("asistenteSinDireccion", direccionId == null);
        model.addAttribute("asistenteMotivo", direccionId == null
                ? "Elige una dirección para consultar sus datos."
                : configuracionService.motivoNoDisponible());
        model.addAttribute("mensajesAsistente", direccionId == null ? List.of() : historial(session, direccionId));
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

    private static void guardar(HttpSession session, Long direccionId, List<MensajeAsistente> historial) {
        List<MensajeAsistente> acotado = historial.size() > MAX_HISTORIAL_SESION
                ? historial.subList(historial.size() - MAX_HISTORIAL_SESION, historial.size())
                : historial;
        session.setAttribute(SESSION_HISTORIAL + direccionId, new ArrayList<>(acotado));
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
