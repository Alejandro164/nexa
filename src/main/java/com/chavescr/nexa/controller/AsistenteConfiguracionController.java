package com.chavescr.nexa.controller;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.exception.AsistenteApiException;
import com.chavescr.nexa.service.AsistenteConfiguracionService;
import com.chavescr.nexa.service.AsistentePermisoService;
import com.chavescr.nexa.service.AsistenteRegistro;
import com.chavescr.nexa.service.AsistenteService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Conexión del Chat Asistente con DeepSeek y permisos por rol de sus consultas
 * (Configuración → Integraciones → Asistente). Es una sola configuración para todo el sistema;
 * {@code /configuracion/**} solo lo abre System Config en {@code SecurityConfig}, así que ningún
 * otro rol llega a estos métodos ni por la pantalla ni por la URL directa.
 */
@Controller
@RequestMapping("/configuracion/asistente")
public class AsistenteConfiguracionController {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private AsistenteConfiguracionService configuracionService;

    @Autowired
    private AsistenteService asistenteService;

    @Autowired
    private AsistentePermisoService permisoService;

    @Autowired
    private AsistenteRegistro registro;

    @PostMapping
    public String guardar(@RequestParam(required = false) String apiKey,
            @RequestParam(required = false) String modelo,
            @RequestParam(defaultValue = "false") boolean activo, Model model, HttpServletResponse response) {
        try {
            String modeloElegido = (modelo == null || modelo.isBlank())
                    ? configuracionService.modeloRespuesta()
                    : modelo.trim();
            configuracionService.guardar(apiKey, modeloElegido, activo);
            notificar(response, "asistenteGuardado", activo
                    ? "Asistente guardado y activo."
                    : "Configuración guardada.");
        } catch (IllegalArgumentException e) {
            notificar(response, "asistenteError", e.getMessage());
        }
        cargar(model);
        return "configuracion/asistente/asistente :: content";
    }

    @PostMapping("/probar")
    public String probar(Model model, HttpServletResponse response) {
        try {
            asistenteService.probarConexion();
            notificar(response, "asistenteGuardado", "Conexión con DeepSeek verificada.");
        } catch (AsistenteApiException e) {
            notificar(response, "asistenteError", e.mensajeParaUsuario());
        } catch (IllegalArgumentException e) {
            notificar(response, "asistenteError", e.getMessage());
        }
        cargar(model);
        return "configuracion/asistente/asistente :: content";
    }

    /** Fragmento de la pestaña «Permisos del chat»; lo carga la shell por HTMX, como en /estudiantes. */
    @GetMapping("/permisos")
    public String permisos(Model model) {
        cargarPermisos(model);
        return "configuracion/asistente/permisos :: content";
    }

    /**
     * Guarda la matriz de permisos del chat. Cada casilla llega como un valor repetido con el
     * nombre del rol ({@code ROLE_DOCENTE=desglose_de_notas}); las herramientas no marcadas de un
     * rol quedan denegadas para ese rol. La validación de nombres la hace el servicio.
     */
    @PostMapping("/permisos")
    public String guardarPermisos(HttpServletRequest request, Model model, HttpServletResponse response) {
        try {
            permisoService.guardar(marcadasPorRol(request), registro.herramientas());
            notificar(response, "asistenteGuardado", "Permisos del chat guardados.");
        } catch (IllegalArgumentException e) {
            notificar(response, "asistenteError", e.getMessage());
        }
        cargarPermisos(model);
        return "configuracion/asistente/permisos :: content";
    }

    /** Reescribe los permisos con los valores por defecto, los mismos de antes de esta pantalla. */
    @PostMapping("/permisos/restablecer")
    public String restablecerPermisos(Model model, HttpServletResponse response) {
        try {
            permisoService.restablecer(registro.herramientas());
            notificar(response, "asistenteGuardado", "Permisos restablecidos a los valores por defecto.");
        } catch (IllegalArgumentException e) {
            notificar(response, "asistenteError", e.getMessage());
        }
        cargarPermisos(model);
        return "configuracion/asistente/permisos :: content";
    }

    private void cargar(Model model) {
        model.addAttribute("asistenteConfig", configuracionService.obtener());
        model.addAttribute("modelosAsistente", configuracionService.modelos());
    }

    private void cargarPermisos(Model model) {
        model.addAttribute("permisosAsistente", permisoService.matriz(registro.herramientas()));
    }

    /** Casillas marcadas por rol, solo con los roles que la matriz conoce. */
    private Map<String, Set<String>> marcadasPorRol(HttpServletRequest request) {
        Map<String, Set<String>> marcadas = new LinkedHashMap<>();
        for (var rol : AsistentePermisoService.ROLES) {
            String[] valores = request.getParameterValues(rol.rol());
            Set<String> herramientas = new LinkedHashSet<>();
            if (valores != null) {
                for (String valor : valores) {
                    if (valor != null && !valor.isBlank()) {
                        herramientas.add(valor.trim());
                    }
                }
            }
            marcadas.put(rol.rol(), herramientas);
        }
        return marcadas;
    }

    private static void notificar(HttpServletResponse response, String evento, String mensaje) {
        String texto = mensaje == null ? "" : mensaje.replace('\r', ' ').replace('\n', ' ').trim();
        try {
            String payload = JSON.writeValueAsString(Map.of(evento, Map.of("mensaje", texto)));
            response.setHeader("HX-Trigger", payload);
        } catch (JsonProcessingException ignored) {
            // Un Map de Strings nunca falla al serializar.
        }
    }
}
