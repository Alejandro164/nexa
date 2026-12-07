package com.chavescr.nexa.controller;

import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;

import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/rendimiento-academico")
public class RendimientoAcademicoController {

    private static final Set<String> TABS_VALIDAS = Set.of(
            "conducta", "notas", "asistencia", "llamadas", "boletas", "apelaciones");

    @GetMapping
    public String index(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestParam(required = false) String tab,
            Model model,
            HttpSession session) {
        requerirDireccion(session);
        String solicitada = tab == null ? "" : tab.trim().toLowerCase();
        String tabNormalizada = TABS_VALIDAS.contains(solicitada) ? solicitada : "conducta";
        model.addAttribute("tabInicial", tabNormalizada);
        if (htmxRequest) {
            return "rendimiento-academico/index :: htmx-content";
        }
        return "rendimiento-academico/index";
    }

    @GetMapping("/notas")
    public String notas(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/notas/notas :: content";
    }

    @GetMapping("/asistencia")
    public String asistencia(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/asistencia/asistencia :: content";
    }

    @GetMapping("/llamadas")
    public String llamadas(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/llamadas/llamadas :: content";
    }

    @GetMapping("/boletas")
    public String boletas(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/boletas/boletas :: content";
    }

    @GetMapping("/conducta")
    public String conducta(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/conducta/conducta :: content";
    }

    @GetMapping("/apelaciones")
    public String apelaciones(HttpSession session) {
        requerirDireccion(session);
        return "rendimiento-academico/apelaciones/apelaciones :: content";
    }

    private void requerirDireccion(HttpSession session) {
        if (session.getAttribute("SESSION_DIRECCION_ID") == null) {
            throw new DireccionNoSeleccionadaException();
        }
    }
}
