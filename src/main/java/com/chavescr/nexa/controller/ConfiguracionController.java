package com.chavescr.nexa.controller;

import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.entity.CorreoConfiguracion;
import com.chavescr.nexa.entity.WhatsAppConfiguracion;
import com.chavescr.nexa.service.AsistenteConfiguracionService;
import com.chavescr.nexa.service.CorreoConfiguracionService;
import com.chavescr.nexa.service.WhatsAppConfiguracionService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/configuracion")
public class ConfiguracionController {

    /** Pestañas que la shell de /configuracion sabe abrir; cualquier otro valor cae en Asistente. */
    private static final Set<String> TABS = Set.of(
            "direccion", "ano-lectivo", "periodos", "niveles-educativos", "materias-nivel", "grupos-secciones",
            "subgrupos-especialidades", "asignacion-docente", "aulas-espacios", "bloques-horarios",
            "horarios-grupo", "feriados", "whatsapp", "correo", "asistente", "permisos-chat", "consumo-ia");

    private final WhatsAppConfiguracionService whatsAppConfiguracionService;
    private final CorreoConfiguracionService correoConfiguracionService;
    private final AsistenteConfiguracionService asistenteConfiguracionService;

    public ConfiguracionController(WhatsAppConfiguracionService whatsAppConfiguracionService,
            CorreoConfiguracionService correoConfiguracionService,
            AsistenteConfiguracionService asistenteConfiguracionService) {
        this.whatsAppConfiguracionService = whatsAppConfiguracionService;
        this.correoConfiguracionService = correoConfiguracionService;
        this.asistenteConfiguracionService = asistenteConfiguracionService;
    }

    @GetMapping
    public String configuracion(@RequestParam(required = false) String tab,
            Model model, HttpServletRequest request, HttpSession session) {
        String solicitada = tab == null ? "" : tab.trim().toLowerCase();
        model.addAttribute("tabInicial", TABS.contains(solicitada) ? solicitada : "asistente");
        Long direccionId = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        model.addAttribute("whatsappConfig", direccionId != null
                ? whatsAppConfiguracionService.obtener(direccionId)
                : WhatsAppConfiguracion.predeterminada(null));
        model.addAttribute("correoConfig", direccionId != null
                ? correoConfiguracionService.obtener(direccionId)
                : CorreoConfiguracion.predeterminada(null));
        model.addAttribute("asistenteConfig", asistenteConfiguracionService.obtener());
        model.addAttribute("modelosAsistente", asistenteConfiguracionService.modelos());
        if ("true".equals(request.getHeader("HX-Request"))) {
            return "configuracion/index :: htmx-content";
        }
        return "configuracion/index";
    }
}
