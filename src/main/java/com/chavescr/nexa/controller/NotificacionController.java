package com.chavescr.nexa.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.NotificacionService;
import com.chavescr.nexa.service.VersionMensajeria;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/notificaciones")
public class NotificacionController {

    private final NotificacionService notificacionService;
    private final VersionMensajeria versiones;

    public NotificacionController(NotificacionService notificacionService, VersionMensajeria versiones) {
        this.notificacionService = notificacionService;
        this.versiones = versiones;
    }

    @GetMapping
    public String dropdown(@AuthenticationPrincipal CustomUserDetails usuario, Model model) {
        model.addAttribute("notificaciones", notificacionService.listarNoLeidas(usuario.getId()));
        return "layout/notificaciones-dropdown :: dropdown-content";
    }

    /** Actualiza el indicador de la campana sin recargar la página. */
    @GetMapping("/contador")
    public String contador(@AuthenticationPrincipal CustomUserDetails usuario, HttpSession session,
            HttpServletResponse response) {
        // El mismo sondeo permite detectar un WebSocket estancado sin consultar mensajes en la BD.
        if (usuario != null && session.getAttribute("SESSION_DIRECCION_ID") != null) {
            response.setHeader("X-Mensajeria-Version", Long.toString(versiones.actual(usuario.getId())));
        }
        return "layout/notificaciones-dropdown :: punto(hayNuevas=${ultimoAvisoNoLeido > 0}, oob=false)";
    }

    @PostMapping("/{id}/leer")
    public String marcarLeida(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario, Model model) {
        notificacionService.marcarLeida(id);
        model.addAttribute("notificaciones", notificacionService.listarNoLeidas(usuario.getId()));
        return "layout/notificaciones-dropdown :: dropdown-content";
    }
}
