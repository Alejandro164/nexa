package com.chavescr.nexa.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.ComunicadosVista;
import com.chavescr.nexa.dto.MensajeriaVista;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.ComunicadoService;
import com.chavescr.nexa.service.MensajeriaService;
import com.chavescr.nexa.service.VersionMensajeria;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Chat y comunicados. La mensajería se actualiza por fragmentos con htmx: abrir una conversación,
 * enviar, reaccionar y actualizar el hilo usan fragmentos de {@code mensajeria.html}
 * (no hay redirect porque el navegador no recarga la página).
 */
@Controller
@RequestMapping("/comunicacion")
public class ComunicacionController {

    private static final String VISTA = "comunicacion/mensajeria/mensajeria";
    private static final String FRAGMENTO_VACIO = VISTA + " :: vacio";

    private static final String COMUNICADOS = "comunicacion/comunicados/comunicados";

    private final MensajeriaService mensajeriaService;
    private final ComunicadoService comunicadoService;
    private final VersionMensajeria versiones;

    public ComunicacionController(MensajeriaService mensajeriaService, ComunicadoService comunicadoService,
            VersionMensajeria versiones) {
        this.versiones = versiones;
        this.mensajeriaService = mensajeriaService;
        this.comunicadoService = comunicadoService;
    }

    @GetMapping
    public String comunicacion(@RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestParam(name = "c", required = false) Long conversacionId,
            @RequestParam(name = "tab", required = false) String pestana,
            @RequestParam(name = "o", required = false) Long oficioId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletRequest request,
            Model model) {
        Long direccionId = direccionId(session);
        // Los avisos de oficios ya emitidos enlazan directamente a esta vista.
        if ("comunicados".equals(pestana)) {
            cargarComunicados(model, usuario.getId(), direccionId, supervisa(request), null, oficioId);
            return htmxRequest ? "comunicacion/comunicados/index :: htmx-content" : "comunicacion/comunicados/index";
        }
        cargarContenido(model, usuario.getId(), direccionId, conversacionId);
        return htmxRequest ? "comunicacion/index :: htmx-content" : "comunicacion/index";
    }

    @GetMapping("/mensajeria")
    public String mensajeria(@RequestParam(name = "c", required = false) Long conversacionId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        cargarContenido(model, usuario.getId(), direccionId(session), conversacionId);
        return VISTA + " :: content";
    }

    // ── Comunicados ───────────────────────────────────────────────────────────

    @GetMapping("/comunicados")
    public String comunicados(@RequestParam(name = "d", required = false) String clave,
            @RequestParam(name = "o", required = false) Long oficioId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletRequest request,
            Model model) {
        cargarComunicados(model, usuario.getId(), direccionId(session), supervisa(request), clave, oficioId);
        return COMUNICADOS + " :: content";
    }

    /** La lista de destinatarios (con o sin búsqueda). Solo administración y dirección. */
    @GetMapping("/comunicados/destinatarios")
    public String destinatarios(@RequestParam(name = "q", required = false) String busqueda,
            @RequestParam(name = "d", required = false) String seleccionada,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        if (!supervisa(request)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return COMUNICADOS + " :: vacio";
        }
        model.addAttribute("destinatarios", comunicadoService.destinatarios(direccionId(session), busqueda));
        model.addAttribute("seleccionada", seleccionada);
        return COMUNICADOS + " :: lista";
    }

    /** Los oficios del destinatario elegido (panel completo: cabecera, filtros y lista). */
    @GetMapping("/comunicados/panel")
    public String panel(@RequestParam(name = "d") String clave, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletRequest request, HttpServletResponse response, Model model) {
        try {
            model.addAttribute("panel", comunicadoService.panel(clave, direccionId(session), usuario.getId(),
                    supervisa(request), null, null, null));
        } catch (IllegalArgumentException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return COMUNICADOS + " :: vacio";
        }
        model.addAttribute("resaltarId", null);
        return COMUNICADOS + " :: panel";
    }

    /** Solo la lista de oficios, al cambiar la búsqueda, el tipo o el año. */
    @GetMapping("/comunicados/oficios")
    public String oficios(@RequestParam(name = "d") String clave,
            @RequestParam(name = "q", required = false) String busqueda,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "anio", required = false) Integer anio,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        try {
            model.addAttribute("panel", comunicadoService.panel(clave, direccionId(session), usuario.getId(),
                    supervisa(request), busqueda, tipo, anio));
        } catch (IllegalArgumentException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return COMUNICADOS + " :: vacio";
        }
        model.addAttribute("resaltarId", null);
        return COMUNICADOS + " :: oficios-lista";
    }

    /** El documento del oficio; abrirlo o descargarlo deja constancia de lectura. */
    @GetMapping("/comunicados/oficio/{id}/documento")
    public ResponseEntity<Resource> documento(@PathVariable Long id,
            @RequestParam(name = "descargar", defaultValue = "false") boolean descargar,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletRequest request) {
        ComunicadosVista.Documento documento;
        try {
            documento = comunicadoService.documento(id, direccionId(session), usuario.getId(), supervisa(request),
                    descargar);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        if (documento.contenido() == null) {
            return ResponseEntity.notFound().build();
        }
        ContentDisposition disposicion = (documento.enLinea() ? ContentDisposition.inline()
                : ContentDisposition.attachment()).filename(documento.nombre(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(documento.tipoContenido()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposicion.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new org.springframework.core.io.ByteArrayResource(documento.contenido()));
    }


    // La lista también viaja en las respuestas de apertura y de sincronización del hilo.
    public record FiltroBandeja(String buscarChat, Boolean sinLeer, Integer paginas) {
        public FiltroBandeja {
            buscarChat = buscarChat == null ? "" : buscarChat.strip();
            sinLeer = Boolean.TRUE.equals(sinLeer);
            paginas = paginas == null ? 1 : Math.max(1, paginas);
        }
    }

    /** Abre una conversación en el panel derecho y refresca la lista (el contador de no leídos baja a 0). */
    @GetMapping("/mensajeria/{id}")
    public String abrir(@PathVariable Long id, @ModelAttribute FiltroBandeja filtro,
            @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletResponse response, Model model) {
        Long direccionId = direccionId(session);
        try {
            cargarHilo(model, id, usuario.getId(), direccionId, filtro);
        } catch (IllegalArgumentException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return FRAGMENTO_VACIO;
        }
        return VISTA + " :: hilo-respuesta";
    }

    // En modo de respaldo se comprueba el cursor antes de consultar la base o renderizar HTML.
    private boolean sinCambios(Long usuarioId, Long version, HttpServletResponse response) {
        long actual = versiones.actual(usuarioId);
        response.setHeader("X-Mensajeria-Version", Long.toString(actual));
        if (version == null || version != actual) return false;
        response.setStatus(HttpStatus.NO_CONTENT.value());
        return true;
    }

    /** Respaldo del encabezado cuando no se puede abrir el WebSocket. */
    @GetMapping("/mensajeria/contador")
    public String contador(@AuthenticationPrincipal CustomUserDetails usuario, HttpSession session,
            @RequestParam(required = false) Long version, HttpServletResponse response, Model model) {
        direccionId(session);
        if (sinCambios(usuario.getId(), version, response)) return FRAGMENTO_VACIO;
        model.addAttribute("mensajesNoLeidos", mensajeriaService.contarNoLeidos(usuario.getId()));
        return "layout/header :: contador";
    }

    @GetMapping("/mensajeria/recientes")
    public String recientes(@AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        model.addAttribute("conversaciones", mensajeriaService.recientes(usuario.getId(), direccionId(session)));
        return "layout/mensajes-dropdown :: content";
    }

    /** Repinta la lista (contadores y vistas previas) sin tocar el hilo abierto. */
    @GetMapping("/mensajeria/lista")
    public String lista(@RequestParam(name = "c", required = false) Long conversacionId,
            @ModelAttribute FiltroBandeja filtro, @RequestParam(defaultValue = "false") boolean mas,
            @RequestParam(required = false) Long version, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletResponse response, Model model) {
        Long direccionId = direccionId(session);
        if (!mas && sinCambios(usuario.getId(), version, response)) return FRAGMENTO_VACIO;
        cargarLista(model, usuario.getId(), direccionId, filtro, mas);
        model.addAttribute("seleccionadaId", conversacionId);
        return VISTA + (mas ? " :: filas" : " :: lista(oob=false)");
    }

    /** Al reconectar se recupera la ventana completa. En vivo solo se anexan mensajes posteriores al cursor. */
    @GetMapping("/mensajeria/{id}/mensajes")
    public String mensajes(@PathVariable Long id, @RequestParam(defaultValue = "0") long desde,
            @RequestParam(defaultValue = "0") long antes, @RequestParam(defaultValue = "0") int visibles,
            @ModelAttribute FiltroBandeja filtro,
            @RequestParam(required = false) String dia, @RequestParam(required = false) Long version,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session,
            HttpServletResponse response, Model model) {
        Long direccionId = direccionId(session);
        try {
            if (antes > 0) {
                model.addAttribute("hilo", mensajeriaService.anteriores(id, usuario.getId(), direccionId, antes));
                model.addAttribute("reaccionesRapidas", MensajeriaService.REACCIONES_RAPIDAS);
                model.addAttribute("anteriores", true);
                return VISTA + " :: mensajes-contenido";
            }
            if (desde == 0 && sinCambios(usuario.getId(), version, response)) return FRAGMENTO_VACIO;
            MensajeriaVista.Hilo hilo = mensajeriaService.abrirDesde(id, usuario.getId(), direccionId, desde, visibles);
            if (desde > 0 && hilo.mensajes().isEmpty()) {
                response.setStatus(HttpStatus.NO_CONTENT.value());
                return FRAGMENTO_VACIO;
            }
            // Si la ráfaga llenó el lote, puede haber un salto. Ofrecer el historial desde el nuevo inicio.
            if (desde > 0 && !hilo.hayAnteriores()) {
                response.setHeader("HX-Reswap", "beforeend");
                model.addAttribute("anexar", true);
                model.addAttribute("diaAnterior", dia);
                // Un envío simultáneo del otro participante también avanza su lectura.
                avisarCambio(response, "LECTURA", id, hilo.leidoHasta());
            }
            ponerHilo(model, hilo, usuario.getId(), direccionId, filtro);
            return VISTA + " :: mensajes";
        } catch (IllegalArgumentException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return FRAGMENTO_VACIO;
        }
    }

    @GetMapping("/mensajeria/mensaje/{mensajeId}/reacciones")
    public String reacciones(@PathVariable Long mensajeId, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletResponse response, Model model) {
        direccionId(session);
        try {
            model.addAttribute("mensajeId", mensajeId);
            model.addAttribute("reacciones", mensajeriaService.reacciones(mensajeId, usuario.getId()));
            return VISTA + " :: reacciones";
        } catch (IllegalArgumentException e) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return FRAGMENTO_VACIO;
        }
    }

    @PostMapping("/mensajeria/{id}/enviar")
    public String enviar(@PathVariable Long id, @RequestParam(required = false) String texto,
            @RequestParam(name = "respuestaA", required = false) Long respuestaId,
            @RequestParam(name = "archivos", required = false) List<MultipartFile> archivos,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletResponse response) {
        direccionId(session);
        try {
            Long ultimo = mensajeriaService.enviar(id, usuario.getId(), texto, respuestaId, archivos);
            return confirmar(response, "MENSAJE", id, ultimo);
        } catch (IllegalArgumentException e) {
            return errorMensaje(response, e.getMessage());
        } catch (IOException e) {
            return errorMensaje(response, "No se pudo guardar el archivo. Intenta de nuevo.");
        }
    }

    @PostMapping("/mensajeria/mensaje/{mensajeId}/reaccion")
    public String reaccionar(@PathVariable Long mensajeId, @RequestParam String emoji,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, HttpServletResponse response) {
        direccionId(session);
        try {
            Long id = mensajeriaService.reaccionar(mensajeId, emoji, usuario.getId());
            return confirmar(response, "REACCION", id, mensajeId);
        } catch (IllegalArgumentException e) {
            return errorMensaje(response, e.getMessage());
        }
    }

    // El emisor también recibe el aviso por HTTP, incluso si el socket se está reconectando.
    private String confirmar(HttpServletResponse response, String tipo, Long id, Long mensaje) {
        avisarCambio(response, tipo, id, mensaje);
        response.setStatus(HttpStatus.NO_CONTENT.value());
        return FRAGMENTO_VACIO;
    }

    private void avisarCambio(HttpServletResponse response, String tipo, Long id, Long mensaje) {
        response.setHeader("HX-Trigger", "{\"msCambio\":{\"aviso\":\"" + tipo + ":" + id + ":" + mensaje + "\"}}");
    }

    @GetMapping("/mensajeria/archivo/{mensajeId}")
    public ResponseEntity<Resource> archivo(@PathVariable Long mensajeId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) throws IOException {
        MensajeriaVista.ArchivoDescarga archivo;
        try {
            archivo = mensajeriaService.archivo(mensajeId, usuario.getId());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        if (!Files.exists(archivo.ruta())) {
            return ResponseEntity.notFound().build();
        }
        // Solo las fotos se muestran en la página; todo lo demás se descarga.
        ContentDisposition disposicion = (archivo.imagen() ? ContentDisposition.inline()
                : ContentDisposition.attachment()).filename(archivo.nombre(), StandardCharsets.UTF_8).build();
        MediaType tipo = archivo.tipoContenido() == null ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(archivo.tipoContenido());
        return ResponseEntity.ok()
                .contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposicion.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(archivo.ruta()));
    }

    @GetMapping("/mensajeria/contactos")
    public String contactos(@RequestParam(name = "q", required = false) String busqueda,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        model.addAttribute("filtrando", busqueda != null && !busqueda.isBlank());
        model.addAttribute("contactos", mensajeriaService.contactos(usuario.getId(), direccionId(session), busqueda));
        return VISTA + " :: contactos";
    }

    /** El selector actualiza el hilo. Desde otra pantalla se abre el módulo con ese hilo seleccionado. */
    @PostMapping("/mensajeria/nueva")
    public String nueva(@RequestParam Long usuarioId, @ModelAttribute FiltroBandeja filtro,
            @RequestParam(defaultValue = "false") boolean abrirPagina, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletRequest request, HttpServletResponse response, Model model) {
        Long direccionId = direccionId(session);
        try {
            Long conversacionId = mensajeriaService.abrirOCrear(usuario.getId(), usuarioId, direccionId);
            if (abrirPagina) {
                model.addAttribute("versionMensajeria", versiones.actual(usuario.getId()));
                model.addAttribute("enfocarRedactor", true);
            }
            cargarHilo(model, conversacionId, usuario.getId(), direccionId, filtro);
            if (abrirPagina) {
                response.setHeader("HX-Push-Url", request.getContextPath() + MensajeriaService.enlace(conversacionId));
                return "comunicacion/index :: htmx-content";
            }
        } catch (IllegalArgumentException e) {
            return errorMensaje(response, e.getMessage());
        }
        return VISTA + " :: hilo-respuesta";
    }

    // ── Apoyo ─────────────────────────────────────────────────────────────────

    // Sin intercambio HTMX en caso de error, se conservan el borrador y los adjuntos.
    private String errorMensaje(HttpServletResponse response, String mensaje) {
        response.setStatus(422);
        String texto = mensaje.replace("\\", "\\\\").replace("\"", "\\\"").replace('\r', ' ').replace('\n', ' ');
        response.setHeader("HX-Trigger", "{\"notify\":{\"type\":\"error\",\"message\":\"" + texto + "\"}}");
        return FRAGMENTO_VACIO;
    }

    private void cargarContenido(Model model, Long usuarioId, Long direccionId, Long conversacionId) {
        model.addAttribute("versionMensajeria", versiones.actual(usuarioId));
        FiltroBandeja filtro = new FiltroBandeja("", false, 1);
        if (conversacionId != null) {
            try {
                cargarHilo(model, conversacionId, usuarioId, direccionId, filtro);
                return;
            } catch (IllegalArgumentException e) {
                // Enlace viejo o conversación ajena: se muestra la lista sin nada abierto.
            }
        }
        cargarLista(model, usuarioId, direccionId, filtro, false);
    }

    private void cargarLista(Model model, Long usuarioId, Long direccionId, FiltroBandeja filtro, boolean mas) {
        var bandeja = mensajeriaService.bandeja(usuarioId, direccionId, filtro.buscarChat(), filtro.sinLeer(),
                filtro.paginas(), mas);
        model.addAttribute("conversaciones", bandeja.filas());
        model.addAttribute("hayMas", bandeja.hayMas());
        model.addAttribute("paginasCargadas", bandeja.paginas());
        model.addAttribute("filtroLista", filtro);
        model.addAttribute("filtrando", filtro.sinLeer() || !filtro.buscarChat().isEmpty());
    }

    private void cargarHilo(Model model, Long conversacionId, Long usuarioId, Long direccionId, FiltroBandeja filtro) {
        ponerHilo(model, mensajeriaService.abrir(conversacionId, usuarioId, direccionId), usuarioId, direccionId, filtro);
    }

    private void ponerHilo(Model model, MensajeriaVista.Hilo hilo, Long usuarioId, Long direccionId, FiltroBandeja filtro) {
        model.addAttribute("hilo", hilo);
        model.addAttribute("seleccionadaId", hilo.id());
        cargarLista(model, usuarioId, direccionId, filtro, false);
        model.addAttribute("reaccionesRapidas", MensajeriaService.REACCIONES_RAPIDAS);
    }

    /**
     * Administración y dirección supervisan: eligen un destinatario y ven el progreso de lectura. Quien no
     * supervisa ve solo los oficios que le llegan.
     */
    private void cargarComunicados(Model model, Long usuarioId, Long direccionId, boolean supervision, String clave,
            Long resaltarId) {
        model.addAttribute("soloPropios", !supervision);
        model.addAttribute("resaltarId", resaltarId);
        List<ComunicadosVista.Destinatario> destinatarios = supervision
                ? comunicadoService.destinatarios(direccionId, null)
                : List.of();
        model.addAttribute("destinatarios", destinatarios);

        String elegida;
        if (!supervision || resaltarId != null) {
            // Desde un aviso, o sin permiso de supervisión: los oficios de la propia persona.
            elegida = "PERSONA-" + usuarioId;
        } else if (clave != null && !clave.isBlank()) {
            elegida = clave;
        } else {
            elegida = destinatarios.isEmpty() ? null : destinatarios.get(0).clave();
        }
        ComunicadosVista.Panel panel = null;
        if (elegida != null) {
            try {
                panel = comunicadoService.panel(elegida, direccionId, usuarioId, supervision, null, null, null);
            } catch (IllegalArgumentException e) {
                // Destinatario que ya no existe: se muestra el panel vacío.
            }
        }
        model.addAttribute("panel", panel);
        model.addAttribute("seleccionada", panel == null ? null : panel.clave());
    }

    private static boolean supervisa(HttpServletRequest request) {
        return request.isUserInRole("ROLE_ADMIN") || request.isUserInRole("ROLE_DIRECTOR");
    }


    private Long direccionId(HttpSession session) {
        Long direccionId = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        if (direccionId == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return direccionId;
    }
}
