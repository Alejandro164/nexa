package com.chavescr.nexa.controller;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.ContextoClase;
import com.chavescr.nexa.entity.ClassroomAdjunto;
import com.chavescr.nexa.entity.ClassroomPublicacion;
import com.chavescr.nexa.entity.ClaveComponente;
import com.chavescr.nexa.entity.TipoPublicacion;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.ClassroomService;
import com.chavescr.nexa.service.ClassroomService.CursorTablon;
import com.chavescr.nexa.service.ClassroomService.DatosPublicacion;
import com.chavescr.nexa.service.ClassroomService.OrdenTablon;
import com.chavescr.nexa.service.MensajeriaService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/classroom")
public class ClassroomController {

    private static final String FRAGMENTO_TABLON = "classroom/clase/tablon/tablon :: content";
    private static final String CAMBIO_COMENTARIO = "classroom/clase/tablon/comentarios :: cambio";
    private static final String FRAGMENTO_TAREAS = "classroom/clase/tareas/tareas :: content";
    private static final String MODAL_DETALLE = "classroom/clase/detalle :: content";
    private static final String CUERPO_TAREA = "classroom/clase/tareas/detalle :: content";
    private static final String FRAGMENTO_MATERIALES = "classroom/clase/materiales/materiales :: content";
    private static final String FRAGMENTO_PERSONAS = "classroom/clase/personas/personas :: content";
    private static final String FRAGMENTO_FORM = "classroom/clase/formulario :: form-content";

    private static final Map<String, String> PESTANAS = new LinkedHashMap<>();
    static {
        PESTANAS.put("tablon", "Tablón");
        PESTANAS.put("tareas", "Tareas");
        PESTANAS.put("materiales", "Materiales");
        PESTANAS.put("personas", "Personas");
    }

    // Rubros de evaluación a los que puede ir una tarea calificable (mismos nombres que Gestión Académica)
    private static final Map<ClaveComponente, String> RUBROS = new LinkedHashMap<>();
    static {
        RUBROS.put(ClaveComponente.TAREA, "Tarea");
        RUBROS.put(ClaveComponente.PROYECTO, "Proyecto");
        RUBROS.put(ClaveComponente.EXAMEN, "Prueba");
        RUBROS.put(ClaveComponente.COTIDIANO, "Trabajo cotidiano");
    }

    private final ClassroomService classroomService;
    private final MensajeriaService mensajeriaService;

    public ClassroomController(ClassroomService classroomService, MensajeriaService mensajeriaService) {
        this.classroomService = classroomService;
        this.mensajeriaService = mensajeriaService;
    }

    // ── Páginas ───────────────────────────────────────────────────────────────

    @GetMapping
    public String index(@RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        model.addAttribute("tarjetas",
                classroomService.listarClases(requerirDireccion(session), usuario.getId(), usuario.getRoles()));
        return htmxRequest ? "classroom/index :: htmx-content" : "classroom/index";
    }

    @GetMapping({"/{claseId:\\d+}", "/clase/{claseId}"})
    public String clase(@PathVariable Long claseId,
            @RequestParam(name = "tab", defaultValue = "tablon") String tab,
            @RequestParam(name = "tarea", required = false) String tarea,
            @RequestParam(name = "material", required = false) String material,
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        model.addAttribute("ctx", contexto(claseId, usuario, session));
        model.addAttribute("pestanas", PESTANAS);
        model.addAttribute("tabInicial", PESTANAS.containsKey(tab) ? tab : "tablon");
        model.addAttribute("conDetalle", tarea != null || material != null);
        return htmxRequest ? "classroom/clase/index :: htmx-content" : "classroom/clase/index";
    }

    // ── Pestañas ──────────────────────────────────────────────────────────────

    @GetMapping("/clase/{claseId}/tablon")
    public String tablon(@PathVariable Long claseId, @RequestParam(required = false) Long antesDe,
            @RequestParam(defaultValue = "RECIENTES") OrdenTablon ordenTablon,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fecha,
            @RequestParam(defaultValue = "0") int reacciones,
            @RequestHeader(value = "HX-Target", required = false) String destino,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        if (antesDe != null || "cr-publicaciones".equals(destino)) {
            CursorTablon cursor = antesDe == null ? null : new CursorTablon(antesDe, fecha, reacciones);
            model.addAttribute("ctx", ctx);
            model.addAttribute("lote", classroomService.loteTablon(ctx, ordenTablon, cursor));
            return "classroom/clase/tablon/tablon :: publicaciones";
        }
        return cargarTablon(ctx, ordenTablon, model);
    }

    @GetMapping("/clase/{claseId}/tareas")
    public String tareas(@PathVariable Long claseId, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, Model model) {
        return cargarTareas(contexto(claseId, usuario, session), model);
    }

    @GetMapping("/clase/{claseId}/materiales")
    public String materiales(@PathVariable Long claseId, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, Model model) {
        return cargarMateriales(contexto(claseId, usuario, session), model);
    }

    @GetMapping("/clase/{claseId}/personas")
    public String personas(@PathVariable Long claseId, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, Model model) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        var estudiantes = classroomService.estudiantes(ctx);
        var personas = Stream.concat(ctx.getDocentes().stream(), estudiantes.stream()).toList();
        model.addAttribute("ctx", ctx);
        model.addAttribute("estudiantes", estudiantes);
        model.addAttribute("destinatarios", mensajeriaService.destinatariosPermitidos(
                ctx.getUsuario(), ctx.getDireccionId(), personas));
        return FRAGMENTO_PERSONAS;
    }

    @GetMapping("/clase/{claseId}/personas/{estudianteId}")
    public String fichaEstudiante(@PathVariable Long claseId, @PathVariable Long estudianteId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        try {
            ContextoClase ctx = contexto(claseId, usuario, session);
            model.addAttribute("ctx", ctx);
            model.addAttribute("ficha", classroomService.fichaEstudiante(ctx, estudianteId));
            return "classroom/clase/personas/ficha :: content";
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    // ── Publicaciones ─────────────────────────────────────────────────────────

    @GetMapping("/clase/{claseId}/form")
    public String formulario(@PathVariable Long claseId, @RequestParam(required = false) TipoPublicacion tipo,
            @RequestParam(required = false) Long publicacionId,
            @RequestParam(required = false) String origen,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        ClassroomPublicacion pub = publicacionId != null ? classroomService.publicacion(ctx, publicacionId) : null;
        model.addAttribute("ctx", ctx);
        model.addAttribute("pub", pub);
        model.addAttribute("desdeTablon", "tablon".equals(origen));
        model.addAttribute("tipo", pub != null ? pub.getTipo() : (tipo != null ? tipo : TipoPublicacion.ANUNCIO));
        model.addAttribute("temas", classroomService.temas(ctx));
        model.addAttribute("rubros", RUBROS);
        model.addAttribute("porcentaje", pub != null ? classroomService.porcentajeComponente(ctx, pub) : null);
        return FRAGMENTO_FORM;
    }

    @PostMapping("/clase/{claseId}/publicacion")
    public String guardarPublicacion(@PathVariable Long claseId,
            @RequestHeader(value = "HX-Target", required = false) String destino,
            @RequestParam(defaultValue = "RECIENTES") OrdenTablon ordenTablon,
            @RequestParam(required = false) Long publicacionId,
            @RequestParam(required = false) TipoPublicacion tipo,
            @RequestParam(required = false) String titulo,
            @RequestParam(required = false) String contenido,
            @RequestParam(required = false) String tema,
            @RequestParam(required = false) String rubrica,
            @RequestParam(required = false) String fechaEntrega,
            @RequestParam(required = false) Integer puntosTotales,
            @RequestParam(required = false) ClaveComponente claveComponente,
            @RequestParam(required = false) Integer porcentaje,
            @RequestParam(required = false) List<MultipartFile> archivos,
            @RequestParam(required = false) String enlaces,
            @RequestParam(required = false) List<Long> quitarAdjunto,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        ClassroomPublicacion guardada;
        try {
            guardada = classroomService.guardarPublicacion(ctx, publicacionId, tipo,
                    new DatosPublicacion(titulo, contenido, tema, rubrica, parseFechaHora(fechaEntrega), puntosTotales,
                            claveComponente, porcentaje, archivos, enlaces, quitarAdjunto));
        } catch (IllegalArgumentException | IOException e) {
            return error(response, e instanceof IOException ? "No se pudo guardar el archivo adjunto." : e.getMessage());
        }
        notificar(response, publicacionId == null ? mensajeCreado(guardada.getTipo()) : "Cambios guardados");
        return panelDe(guardada.getTipo(), destino, ordenTablon, ctx, model);
    }

    @PostMapping("/clase/{claseId}/publicacion/{publicacionId}/eliminar")
    public String eliminarPublicacion(@PathVariable Long claseId, @PathVariable Long publicacionId,
            @RequestHeader(value = "HX-Target", required = false) String destino,
            @RequestParam(defaultValue = "RECIENTES") OrdenTablon ordenTablon,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        TipoPublicacion tipo;
        try {
            tipo = classroomService.eliminarPublicacion(ctx, publicacionId);
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        notificar(response, "Publicación eliminada");
        return panelDe(tipo, destino, ordenTablon, ctx, model);
    }

    // ── Interacciones del tablón ──────────────────────────────────────────────

    @PostMapping("/clase/{claseId}/publicacion/{publicacionId}/me-gusta")
    public String meGusta(@PathVariable Long claseId, @PathVariable Long publicacionId, @RequestParam boolean activo,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            model.addAttribute("resumen", classroomService.meGusta(ctx, publicacionId, activo));
            model.addAttribute("ctx", ctx);
            return "classroom/clase/tablon/tablon :: reaccion";
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    @GetMapping("/clase/{claseId}/publicacion/{publicacionId}/comentarios")
    public String comentarios(@PathVariable Long claseId, @PathVariable Long publicacionId,
            @RequestParam(required = false) Long antesDe, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, Model model, HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            model.addAttribute("ctx", ctx);
            model.addAttribute("lote", classroomService.comentarios(ctx, publicacionId, antesDe));
            return antesDe == null ? "classroom/clase/tablon/comentarios :: content"
                    : "classroom/clase/tablon/comentarios :: lista";
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    @PostMapping("/clase/{claseId}/publicacion/{publicacionId}/comentarios")
    public String comentar(@PathVariable Long claseId, @PathVariable Long publicacionId,
            @RequestParam(required = false) String contenido,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            model.addAttribute("cambio", classroomService.comentar(ctx, publicacionId, contenido));
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        model.addAttribute("ctx", ctx);
        return CAMBIO_COMENTARIO;
    }

    @PostMapping("/clase/{claseId}/comentario/{comentarioId}/eliminar")
    public String eliminarComentario(@PathVariable Long claseId, @PathVariable Long comentarioId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            model.addAttribute("cambio", classroomService.eliminarComentario(ctx, comentarioId));
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        model.addAttribute("ctx", ctx);
        return CAMBIO_COMENTARIO;
    }

    @GetMapping("/clase/{claseId}/material/{materialId}")
    public String detalleMaterial(@PathVariable Long claseId, @PathVariable Long materialId,
            @RequestParam(required = false) String origen,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            ClassroomPublicacion material = classroomService.publicacion(ctx, materialId);
            if (material.getTipo() != TipoPublicacion.MATERIAL) {
                return error(response, "Material no encontrado");
            }
            model.addAttribute("ctx", ctx);
            model.addAttribute("pub", material);
            model.addAttribute("desdeTablon", "tablon".equals(origen));
            return MODAL_DETALLE;
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    // ── Tareas: detalle, entrega y calificación ───────────────────────────────

    @GetMapping("/clase/{claseId}/tarea/{tareaId}")
    public String detalleTarea(@PathVariable Long claseId, @PathVariable Long tareaId,
            @RequestParam(required = false) String origen,
            @RequestParam(defaultValue = "false") boolean modificarEntrega,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            cargarDetalle(ctx, tareaId, model);
            model.addAttribute("modificarEntrega", modificarEntrega);
            model.addAttribute("desdeTablon", "tablon".equals(origen));
            return MODAL_DETALLE;
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    @GetMapping("/clase/{claseId}/tarea/{tareaId}/revision/{estudianteId}")
    public String revisarEntrega(@PathVariable Long claseId, @PathVariable Long tareaId, @PathVariable Long estudianteId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            ClassroomPublicacion tarea = datosTarea(ctx, tareaId, model);
            model.addAttribute("f", classroomService.revisionEntrega(ctx, tarea, estudianteId));
            return "classroom/clase/tareas/revision :: content";
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
    }

    @PostMapping("/clase/{claseId}/tarea/{tareaId}/entregar")
    public String entregar(@PathVariable Long claseId, @PathVariable Long tareaId,
            @RequestParam(required = false) String texto,
            @RequestParam(required = false) List<MultipartFile> archivos,
            @RequestParam(required = false) Long entregaId,
            @RequestParam(required = false) List<Long> quitarAdjunto,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            classroomService.entregar(ctx, tareaId, texto, archivos, entregaId, quitarAdjunto);
        } catch (IllegalArgumentException | IOException e) {
            return error(response, e instanceof IOException ? "No se pudo guardar el archivo." : e.getMessage());
        }
        notificar(response, entregaId == null ? "Tarea entregada" : "Entrega actualizada");
        return cargarDetalle(ctx, tareaId, model);
    }

    @PostMapping("/clase/{claseId}/tarea/{tareaId}/anular")
    public String anularEntrega(@PathVariable Long claseId, @PathVariable Long tareaId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            classroomService.anularEntrega(ctx, tareaId);
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        notificar(response, "Entrega anulada. Puedes modificarla y volver a entregar.");
        return cargarDetalle(ctx, tareaId, model);
    }

    @PostMapping("/clase/{claseId}/entrega/archivo/{adjuntoId}/quitar")
    public String quitarArchivoEntrega(@PathVariable Long claseId, @PathVariable Long adjuntoId,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        Long tareaId;
        try {
            tareaId = classroomService.quitarArchivoEntrega(ctx, adjuntoId);
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        return cargarDetalle(ctx, tareaId, model);
    }

    @PostMapping("/clase/{claseId}/tarea/{tareaId}/calificar")
    public String calificar(@PathVariable Long claseId, @PathVariable Long tareaId,
            @RequestParam Long estudianteId,
            @RequestParam(required = false) String puntos,
            @RequestParam(required = false) String comentario,
            @RequestParam(defaultValue = "[]") String marcas,
            @RequestParam(defaultValue = "{}") String reparto,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session, Model model,
            HttpServletResponse response) {
        ContextoClase ctx = contexto(claseId, usuario, session);
        try {
            classroomService.calificar(ctx, tareaId, estudianteId, parseEntero(puntos), comentario, marcas, reparto);
        } catch (IllegalArgumentException e) {
            return error(response, e.getMessage());
        }
        // promedioDesactualizado: mismo evento que emite Gestión Académica al calificar
        response.setHeader("HX-Trigger", "{\"classroomGuardado\":{\"mensaje\":\"Trabajo devuelto al estudiante\"},"
                + "\"promedioDesactualizado\":\"\"}");
        return cargarDetalle(ctx, tareaId, model);
    }

    // ── Descarga de adjuntos ──────────────────────────────────────────────────

    @GetMapping("/adjunto/{adjuntoId}")
    public ResponseEntity<Resource> descargar(@PathVariable Long adjuntoId,
            @RequestParam(defaultValue = "false") boolean revision,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) throws MalformedURLException {
        Long direccionId = requerirDireccion(session);
        ClassroomAdjunto adjunto;
        try {
            adjunto = classroomService.adjuntoParaDescarga(direccionId, adjuntoId, usuario.getId(), usuario.getRoles());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        MediaType tipo = MediaTypeFactory.getMediaType(adjunto.getNombre()).orElse(MediaType.APPLICATION_OCTET_STREAM);
        boolean enLinea = MediaType.APPLICATION_PDF.includes(tipo)
                || ("image".equals(tipo.getType()) && !"svg+xml".equals(tipo.getSubtype()));
        ContentDisposition disposicion = (enLinea ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(adjunto.getNombre(), StandardCharsets.UTF_8)
                .build();
        try {
            // El visor necesita leer los bytes en el mismo origen. La descarga normal conserva el original.
            if (revision && adjunto.getEntrega() != null && adjunto.isAnotable()
                    && (adjunto.isOfficeRevision() || adjunto.getClaveR2() != null)) {
                var contenido = classroomService.abrirParaRevision(adjunto);
                if (contenido.isEmpty()) return ResponseEntity.status(adjunto.isOfficeRevision() ? 422 : 404).build();
                return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                        .contentType(adjunto.isPdfRevision() ? MediaType.APPLICATION_PDF : MediaType.APPLICATION_OCTET_STREAM)
                        .header("X-Content-Type-Options", "nosniff")
                        .body(new InputStreamResource(contenido.get()));
            }
            if (adjunto.getClaveR2() != null) {
                return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                        .location(classroomService.firmarDescarga(adjunto, disposicion.toString())).build();
            }
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        Path ruta = classroomService.rutaFisica(adjunto);
        if (!Files.isReadable(ruta)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposicion.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new UrlResource(ruta.toUri()));
    }

    // ── Internos ──────────────────────────────────────────────────────────────

    private String panelDe(TipoPublicacion tipo, String destino, OrdenTablon orden, ContextoClase ctx, Model model) {
        if ("tablon-panel".equals(destino)) {
            return cargarTablon(ctx, orden, model);
        }
        return switch (tipo) {
            case ANUNCIO -> cargarTablon(ctx, orden, model);
            case TAREA -> cargarTareas(ctx, model);
            case MATERIAL -> cargarMateriales(ctx, model);
        };
    }

    private String cargarTablon(ContextoClase ctx, OrdenTablon orden, Model model) {
        model.addAttribute("ctx", ctx);
        model.addAttribute("lote", classroomService.loteTablon(ctx, orden, null));
        model.addAttribute("proximas", classroomService.proximasEntregas(ctx));
        return FRAGMENTO_TABLON;
    }

    private String cargarTareas(ContextoClase ctx, Model model) {
        var grupos = classroomService.porTema(ctx, TipoPublicacion.TAREA);
        model.addAttribute("ctx", ctx);
        model.addAttribute("grupos", grupos);
        model.addAttribute("totalPublicaciones", grupos.values().stream().mapToInt(List::size).sum());
        model.addAttribute("gestionables", classroomService.componentesGestionables(ctx, grupos));
        if (ctx.getRol().isEstudiante()) {
            model.addAttribute("misEntregas", classroomService.entregasPropias(ctx));
        } else if (ctx.getRol().isRevision()) {
            model.addAttribute("porRevisar", classroomService.entregasPorRevisar(ctx, grupos));
        }
        return FRAGMENTO_TAREAS;
    }

    private String cargarMateriales(ContextoClase ctx, Model model) {
        var grupos = classroomService.porTema(ctx, TipoPublicacion.MATERIAL);
        model.addAttribute("ctx", ctx);
        model.addAttribute("grupos", grupos);
        model.addAttribute("totalPublicaciones", grupos.values().stream().mapToInt(List::size).sum());
        return FRAGMENTO_MATERIALES;
    }

    private ClassroomPublicacion datosTarea(ContextoClase ctx, Long tareaId, Model model) {
        ClassroomPublicacion tarea = classroomService.tarea(ctx, tareaId);
        model.addAttribute("ctx", ctx);
        model.addAttribute("pub", tarea);
        model.addAttribute("tarea", tarea);
        var ponderacion = classroomService.ponderacionTarea(ctx, tarea);
        model.addAttribute("pesoRubro", ponderacion != null ? ponderacion.pesoRubro() : null);
        model.addAttribute("pesoTarea", ponderacion != null ? ponderacion.pesoFinal() : null);
        model.addAttribute("maximoPuntos", ponderacion != null && ponderacion.puntosTotales() != null
                ? ponderacion.puntosTotales() : tarea.getPuntosTotales());
        return tarea;
    }

    private String cargarDetalle(ContextoClase ctx, Long tareaId, Model model) {
        ClassroomPublicacion tarea = datosTarea(ctx, tareaId, model);
        if (ctx.getRol().isEstudiante()) {
            model.addAttribute("entrega", classroomService.entregaPropia(ctx, tarea));
            model.addAttribute("nota", classroomService.notaPropia(ctx, tarea));
        } else {
            model.addAttribute("filas", classroomService.filasEntrega(ctx, tarea));
        }
        return CUERPO_TAREA;
    }

    private ContextoClase contexto(Long claseId, CustomUserDetails usuario, HttpSession session) {
        return classroomService.contexto(requerirDireccion(session), claseId, usuario.getId(), usuario.getRoles());
    }

    private String mensajeCreado(TipoPublicacion tipo) {
        return switch (tipo) {
            case ANUNCIO -> "Anuncio publicado";
            case TAREA -> "Tarea asignada";
            case MATERIAL -> "Material publicado";
        };
    }

    // 422: htmx no reemplaza el contenido, así el formulario conserva lo escrito; el HX-Trigger sí se procesa.
    private String error(HttpServletResponse response, String mensaje) {
        response.setStatus(422);
        response.setHeader("HX-Trigger", "{\"classroomError\":{\"mensaje\":\"" + escaparJson(mensaje) + "\"}}");
        return "classroom/clase/comunes :: vacio";
    }

    private void notificar(HttpServletResponse response, String mensaje) {
        response.setHeader("HX-Trigger", "{\"classroomGuardado\":{\"mensaje\":\"" + escaparJson(mensaje) + "\"}}");
    }

    private String escaparJson(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private Long requerirDireccion(HttpSession session) {
        Long id = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        if (id == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }

    private LocalDateTime parseFechaHora(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Fecha de entrega no válida");
        }
    }

    private Integer parseEntero(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Los puntos deben ser un número entero");
        }
    }
}
