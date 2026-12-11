package com.chavescr.nexa.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.service.AsistenteConsumoService;

/**
 * Consumo estimado de DeepSeek agrupado por institución, dentro de /configuracion (solo System Config).
 */
@Controller
@RequestMapping("/configuracion/asistente/consumo")
public class AsistenteConsumoController {

    @Autowired
    private AsistenteConsumoService asistenteConsumoService;

    @GetMapping
    public String panel(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) String actividad,
            @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            Model model) {
        cargar(model, q, campo, mes, actividad, pagina, tamano);
        return "configuracion/asistente/consumo-panel :: content";
    }

    @GetMapping("/lista")
    public String lista(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) String actividad,
            @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            Model model) {
        cargar(model, q, campo, mes, actividad, pagina, tamano);
        return "configuracion/asistente/consumo-lista :: content";
    }

    @GetMapping("/institucion/{institucionId}")
    public String detalle(
            @PathVariable Long institucionId,
            @RequestParam(required = false) String mes,
            Model model) {
        model.addAttribute("detalle", asistenteConsumoService.detalleInstitucion(institucionId, mes));
        return "configuracion/asistente/consumo-detalle :: modal";
    }

    private void cargar(Model model, String q, String campo, String mes, String actividad, int pagina, int tamano) {
        model.addAttribute("consumo", asistenteConsumoService.listarPorInstitucion(
                q, campo, mes, actividad, pagina, tamano));
    }
}
