package com.chavescr.nexa.controller;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.CargaEstudiantesVistas.Resultado;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.service.CargaEstudiantesService;
import com.chavescr.nexa.service.CargaEstudiantesService.ArchivoErrores;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/configuracion-institucional/cargas-estudiantes")
public class CargaEstudiantesController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    @Autowired
    private CargaEstudiantesService cargaEstudiantesService;

    @GetMapping
    public String panel(
            @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            Model model,
            HttpSession session) {
        cargar(model, requerirDireccion(session), pagina, tamano);
        return "configuracion-institucional/cargas-estudiantes/panel :: content";
    }

    @GetMapping("/importar")
    public String modalImportar(
            @RequestParam(defaultValue = "10") int tamano,
            Model model,
            HttpSession session) {
        requerirDireccion(session);
        model.addAttribute("tamano", tamano);
        return "configuracion-institucional/cargas-estudiantes/importar :: form-content";
    }

    @GetMapping("/plantilla")
    public ResponseEntity<byte[]> plantilla() throws IOException {
        return excel(cargaEstudiantesService.plantilla(), "plantilla-carga-estudiantes.xlsx");
    }

    @GetMapping("/ejemplo")
    public ResponseEntity<byte[]> ejemplo(HttpSession session) throws IOException {
        return excel(cargaEstudiantesService.ejemplo(requerirDireccion(session)),
                "ejemplo-carga-estudiantes.xlsx");
    }

    @PostMapping
    public String importar(
            @RequestParam(value = "archivo", required = false) MultipartFile archivo,
            @RequestParam(defaultValue = "10") int tamano,
            Model model,
            HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            Resultado resultado = cargaEstudiantesService.importar(
                    direccionId, usuarioId(session), archivo);
            if (resultado.cargaId() == null) {
                return errorEnModal(model, response, resultado.mensaje());
            }
            cargar(model, direccionId, 1, tamano);
            response.setHeader("HX-Trigger", trigger(resultado));
            return "configuracion-institucional/cargas-estudiantes/panel :: content";
        } catch (IllegalArgumentException e) {
            return errorEnModal(model, response, e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, HttpSession session) {
        model.addAttribute("detalle", cargaEstudiantesService.detalle(requerirDireccion(session), id));
        return "configuracion-institucional/cargas-estudiantes/detalle :: form-content";
    }

    @GetMapping("/{id}/errores")
    public ResponseEntity<byte[]> errores(@PathVariable Long id, HttpSession session) {
        try {
            ArchivoErrores archivo = cargaEstudiantesService.leerErrores(requerirDireccion(session), id);
            return excel(archivo.contenido(), archivo.nombre());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/deshacer")
    public String deshacer(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            Model model,
            HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            String mensaje = cargaEstudiantesService.deshacer(direccionId, id);
            cargar(model, direccionId, pagina, tamano);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"" + escapar(mensaje) + "\"}}");
        } catch (IllegalArgumentException e) {
            cargar(model, direccionId, pagina, tamano);
            response.setHeader("HX-Trigger", error(e.getMessage()));
        }
        return "configuracion-institucional/cargas-estudiantes/panel :: content";
    }

    private void cargar(Model model, Long direccionId, int pagina, int tamano) {
        model.addAttribute("historial", cargaEstudiantesService.listar(direccionId, pagina, tamano));
    }

    private String errorEnModal(Model model, HttpServletResponse response, String mensaje) {
        model.addAttribute("errorImportar", mensaje);
        response.setHeader("HX-Retarget", "#carga-importar-error");
        response.setHeader("HX-Reswap", "innerHTML");
        return "configuracion-institucional/cargas-estudiantes/importar :: error-linea";
    }

    private ResponseEntity<byte[]> excel(byte[] bytes, String nombre) {
        String seguro = nombre.replace("\"", "");
        String codificado = URLEncoder.encode(seguro, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + seguro + "\"; filename*=UTF-8''" + codificado)
                .contentType(XLSX)
                .body(bytes);
    }

    private static String trigger(Resultado resultado) {
        String evento = resultado.error() ? "institucionalError" : "institucionalGuardado";
        StringBuilder json = new StringBuilder();
        json.append("{\"").append(evento).append("\":{\"mensaje\":\"")
                .append(escapar(resultado.mensaje())).append("\"}");
        if (resultado.cargaId() != null) {
            json.append(",\"abrirDetalleCarga\":{\"id\":").append(resultado.cargaId()).append("}");
        }
        json.append("}");
        return json.toString();
    }

    private static String error(String mensaje) {
        return "{\"institucionalError\":{\"mensaje\":\"" + escapar(mensaje) + "\"}}";
    }

    private static String escapar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "");
    }

    private static Long requerirDireccion(HttpSession session) {
        Long direccionId = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        if (direccionId == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return direccionId;
    }

    private static Long usuarioId(HttpSession session) {
        return (Long) session.getAttribute("SESSION_USUARIO_ID");
    }
}
