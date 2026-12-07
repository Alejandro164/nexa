package com.chavescr.nexa.controller;

import java.util.Collection;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.RendimientoAcademicoService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/rendimiento-academico")
public class RendimientoAcademicoController {

    private static final Set<String> TABS_VALIDAS = Set.of(
            "conducta", "notas", "asistencia", "llamadas", "boletas", "apelaciones");

    @Autowired
    private RendimientoAcademicoService rendimientoService;

    @GetMapping
    public String index(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) Long periodoId,
            Model model,
            HttpSession session) {
        requerirDireccion(session);
        String solicitada = tab == null ? "" : tab.trim().toLowerCase();
        String tabNormalizada = TABS_VALIDAS.contains(solicitada) ? solicitada : "conducta";
        model.addAttribute("tabInicial", tabNormalizada);
        model.addAttribute("periodoInicial", periodoId);
        if (htmxRequest) {
            return "rendimiento-academico/index :: htmx-content";
        }
        return "rendimiento-academico/index";
    }

    @PostMapping("/cambiar-estudiante")
    public String cambiarEstudiante(
            @RequestParam Long estudianteId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = usuario.getId();
        Collection<String> roles = usuario.getRoles();
        if (rendimientoService.puedeSeleccionarEstudiante(direccionId, usuarioId, roles, estudianteId)) {
            session.setAttribute(RendimientoAcademicoService.SESSION_ESTUDIANTE_ID, estudianteId);
            response.setHeader("HX-Trigger", "estudianteCambiado");
        }
        model.addAttribute("menuEstudiante",
                rendimientoService.menuEstudiante(direccionId, usuarioId, roles, estudianteActual(session)));
        model.addAttribute("sincronizarSwitcher", false);
        return "layout/aside :: estudiante-switcher";
    }

    @GetMapping("/conducta")
    public String conducta(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.conducta(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/conducta/conducta :: content";
    }

    @GetMapping("/notas")
    public String notas(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.notas(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/notas/notas :: content";
    }

    @GetMapping("/notas/detalle")
    public String detalleRubros(
            @RequestParam Long materiaId,
            @RequestParam String clave,
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        try {
            var resultado = rendimientoService.detalleRubros(
                    direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session),
                    periodoId, materiaId, clave);
            model.addAttribute("escala", resultado.escala());
            model.addAttribute("detalle", resultado.detalle());
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "notas/detalle-por-materia :: registros";
    }

    @GetMapping("/notas/promedio-materia")
    public String promedioMateria(
            @RequestParam Long materiaId,
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        try {
            model.addAttribute("resumen", rendimientoService.detallePromedioMateria(
                    direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session),
                    periodoId, materiaId));
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "rendimiento-academico/notas/resumen-promedio :: materia";
    }

    @GetMapping("/notas/promedio-general")
    public String promedioGeneral(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        try {
            model.addAttribute("resumen", rendimientoService.detallePromedioGeneral(
                    direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "rendimiento-academico/notas/resumen-promedio :: general";
    }

    @GetMapping("/asistencia")
    public String asistencia(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.asistencia(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/asistencia/asistencia :: content";
    }

    @GetMapping("/llamadas")
    public String llamadas(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.llamadas(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/llamadas/llamadas :: content";
    }

    @GetMapping("/boletas")
    public String boletas(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.boletas(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/boletas/boletas :: content";
    }

    @GetMapping("/apelaciones")
    public String apelaciones(
            @RequestParam(required = false) Long periodoId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model,
            HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("vista", rendimientoService.apelaciones(
                direccionId, usuario.getId(), usuario.getRoles(), estudianteActual(session), periodoId));
        return "rendimiento-academico/apelaciones/apelaciones :: content";
    }

    private static Long requerirDireccion(HttpSession session) {
        Object raw = session.getAttribute("SESSION_DIRECCION_ID");
        if (!(raw instanceof Long id)) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }

    private static Long estudianteActual(HttpSession session) {
        Object raw = session.getAttribute(RendimientoAcademicoService.SESSION_ESTUDIANTE_ID);
        return raw instanceof Long id ? id : null;
    }
}
