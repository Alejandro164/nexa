package com.chavescr.nexa.controller;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.entity.ContactoExterno;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.service.ContactoExternoService;
import com.chavescr.nexa.service.DirectorioContactoService;
import com.chavescr.nexa.service.DirectorioContactoService.Filtros;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/contacto")
public class ContactoController {

    @Autowired
    private DirectorioContactoService directorioService;

    @Autowired
    private ContactoExternoService contactoExternoService;

    @GetMapping
    public String contacto(Model model, HttpSession session, HttpServletRequest request) {
        cargarDirectorio("estudiantes", new Filtros("", "todas", null, "", "", "", 1, 10),
                false, requerirDireccion(session), model);
        return "true".equalsIgnoreCase(request.getHeader("HX-Request"))
                ? "contacto/index :: htmx-content" : "contacto/index";
    }

    @GetMapping("/{tipo:estudiantes|personal|padres|grupos}")
    public String directorio(@PathVariable String tipo, @ModelAttribute Filtros filtros,
            @RequestParam(defaultValue = "false") boolean soloResultados, Model model, HttpSession session) {
        cargarDirectorio(tipo, filtros, soloResultados, requerirDireccion(session), model);
        return soloResultados ? "contacto/directorio :: resultados" : "contacto/directorio :: content";
    }

    private void cargarDirectorio(String tipo, Filtros filtros, boolean soloResultados, Long direccionId, Model model) {
        model.addAttribute("tipo", tipo);
        model.addAttribute("filtros", filtros);
        model.addAttribute("soloResultados", soloResultados);
        boolean mostrarNiveles = !soloResultados && !"personal".equals(tipo);
        boolean grupos = "grupos".equals(tipo);
        List<NivelAcademico> niveles = mostrarNiveles || grupos ? directorioService.grupos(direccionId) : List.of();
        model.addAttribute("directorio", grupos ? directorioService.listarGrupos(niveles, filtros)
                : directorioService.listarPersonas(direccionId, tipo, filtros));
        if (mostrarNiveles) {
            model.addAttribute("grados", niveles.stream().map(NivelAcademico::getGrado).distinct().toList());
            model.addAttribute("secciones", niveles.stream().map(NivelAcademico::getSeccion).distinct().sorted().toList());
        }
    }

    // ─── DIRECCIONES (contactos externos) ─────────────────────

    @GetMapping("/direcciones")
    public String direcciones(@RequestParam(required = false) String q, Model model, HttpSession session) {
        cargarDirecciones(model, direccionId(session), q);
        return "contacto/direcciones/direcciones :: content";
    }

    @GetMapping("/direcciones/lista")
    public String direccionesLista(@RequestParam(required = false) String q, Model model, HttpSession session) {
        cargarDirecciones(model, direccionId(session), q);
        return "contacto/direcciones/lista :: content";
    }

    @GetMapping("/direcciones/form")
    public String direccionesFormCrear(Model model, HttpSession session) {
        requerirDireccion(session);
        model.addAttribute("contacto", new ContactoExterno());
        return "contacto/direcciones/formulario :: form-content";
    }

    @GetMapping("/direcciones/form/{id}")
    public String direccionesFormEditar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("contacto", contactoExternoService.obtenerPorId(direccionId, id));
        return "contacto/direcciones/formulario :: form-content";
    }

    @PostMapping("/direcciones")
    public String direccionesGuardar(
            @RequestParam(required = false) Long id,
            @RequestParam String nombre,
            @RequestParam String tipo,
            @RequestParam(required = false) String direccion,
            @RequestParam(required = false) String telefono,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String sitioWeb,
            @RequestParam(defaultValue = "true") boolean activo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            contactoExternoService.guardar(direccionId, id, nombre, tipo, direccion, telefono, email, sitioWeb, activo);
            cargarDirecciones(model, direccionId, null);
            return "contacto/direcciones/lista :: content";
        } catch (Exception e) {
            response.setHeader("HX-Retarget", "#contacto-direcciones-modal");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute("error", e.getMessage());
            ContactoExterno contacto = new ContactoExterno();
            contacto.setId(id);
            contacto.setNombre(nombre);
            contacto.setTipo(tipo);
            contacto.setDireccionFisica(direccion);
            contacto.setTelefono(telefono);
            contacto.setEmail(email);
            contacto.setSitioWeb(sitioWeb);
            contacto.setActivo(activo);
            model.addAttribute("contacto", contacto);
            return "contacto/direcciones/formulario :: form-content";
        }
    }

    @DeleteMapping("/direcciones/{id}")
    public String direccionesEliminar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        contactoExternoService.eliminar(direccionId, id);
        cargarDirecciones(model, direccionId, null);
        return "contacto/direcciones/lista :: content";
    }

    // ─── CARGA DE DATOS ──────────────────────────────────────────

    private void cargarDirecciones(Model model, Long direccionId, String q) {
        List<ContactoExterno> direcciones = direccionId == null ? List.of()
                : contactoExternoService.listar(direccionId, q);
        model.addAttribute("direcciones", direcciones);
        model.addAttribute("qDirecciones", q);
    }

    // ─── HELPERS ─────────────────────────────────────────────────

    private Long direccionId(HttpSession session) {
        return (Long) session.getAttribute("SESSION_DIRECCION_ID");
    }

    private Long requerirDireccion(HttpSession session) {
        Long id = direccionId(session);
        if (id == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }
}
