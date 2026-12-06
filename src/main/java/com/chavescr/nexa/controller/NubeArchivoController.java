package com.chavescr.nexa.controller;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.TipoNodo;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.DisposicionContenido;
import com.chavescr.nexa.service.NubeAccesoService;
import com.chavescr.nexa.service.NubeNodoService;
import com.chavescr.nexa.service.NubePermisoService;

import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/nube-nexa/archivos")
public class NubeArchivoController {

    private static final Set<String> FORMATOS_OFFICE = Set.of(
            "DOCX", "DOC", "XLSX", "XLS", "PPTX", "PPT", "ODT", "ODS", "ODP");

    @Autowired
    private NubeNodoService nubeNodoService;

    @Autowired
    private NubeAccesoService nubeAccesoService;

    @Autowired
    private NubePermisoService nubePermisoService;

    @GetMapping("/preview/{id}")
    public ResponseEntity<?> preview(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = direccionId(session);
        NubeNodo archivo = archivoVisible(id, direccionId, usuario);
        if (archivo == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        nubeNodoService.registrarAcceso(id);
        String ext = archivo.getExtension();
        if (ext != null && FORMATOS_OFFICE.contains(ext.toUpperCase(Locale.ROOT))) {
            if (nubeNodoService.generarPreview(id)) {
                return redirigir(() -> nubeNodoService.urlPrevisualizacion(id, direccionId));
            }
            return vistaNoDisponible(archivo, id);
        }
        return ver(id, usuario, session);
    }

    @GetMapping("/ver/{id}")
    public ResponseEntity<?> ver(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = direccionId(session);
        NubeNodo archivo = archivoVisible(id, direccionId, usuario);
        if (archivo == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        nubeNodoService.registrarAcceso(id);
        return entregar(archivo, direccionId, false);
    }

    @GetMapping("/descargar/{id}")
    public ResponseEntity<?> descargar(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = direccionId(session);
        NubeNodo archivo = archivoVisible(id, direccionId, usuario);
        if (archivo == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return entregar(archivo, direccionId, true);
    }

    private ResponseEntity<?> entregar(NubeNodo archivo, Long direccionId, boolean adjunto) {
        if (archivo.getUrlArchivo() == null) {
            return ResponseEntity.notFound().build();
        }
        String prefijo = nubeNodoService.prefijoDe(direccionId);
        if (nubeNodoService.almacenConfigurado() && archivo.getUrlArchivo().startsWith(prefijo + "/")) {
            return redirigir(() -> nubeNodoService.urlDescarga(archivo.getId(), direccionId, adjunto));
        }
        Optional<Path> local = nubeNodoService.archivoLocalLegado(archivo.getUrlArchivo());
        if (local.isPresent()) {
            try {
                Resource resource = new UrlResource(local.get().toUri());
                String contentType = Files.probeContentType(local.get());
                if (contentType == null) {
                    contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
                }
                String disposicion = adjunto
                        ? DisposicionContenido.adjunto(archivo.getNombre())
                        : DisposicionContenido.inline(archivo.getNombre());
                return ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(contentType))
                        .header(HttpHeaders.CONTENT_DISPOSITION, disposicion)
                        .body(resource);
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
        }
        if (!nubeNodoService.almacenConfigurado()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("El almacenamiento de la nube (Cloudflare R2) no está configurado.");
        }
        return ResponseEntity.notFound().build();
    }

    private ResponseEntity<String> redirigir(java.util.function.Supplier<String> url) {
        try {
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url.get())).build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(e.getMessage());
        }
    }

    private ResponseEntity<ByteArrayResource> vistaNoDisponible(NubeNodo archivo, Long id) {
        String html = """
                <!DOCTYPE html>
                <html><head><meta charset="UTF-8"><style>
                body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;display:flex;align-items:center;justify-content:center;
                height:100vh;margin:0;background:#f8fafc;color:#334155}
                .card{text-align:center;padding:2rem 2.25rem;background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;
                box-shadow:0 8px 24px rgba(15,23,42,.08);max-width:420px}
                h3{margin:0 0 .5rem;font-size:1.1rem;color:#0f172a;font-weight:600}
                p{margin:0 0 1.4rem;font-size:.88rem;color:#64748b;line-height:1.5}
                a{display:inline-block;padding:.6rem 1.35rem;background:#2d5a87;color:white;
                text-decoration:none;border-radius:8px;font-weight:600;font-size:.86rem}
                </style></head><body><div class="card">
                <h3>Vista previa no disponible</h3>
                <p>No se pudo generar la previsualización para <strong>%s</strong>.
                Puedes descargar el archivo original.</p>
                <a href="/nube-nexa/descargar/%d">Descargar archivo</a>
                </div></body></html>""".formatted(escapar(archivo.getNombre()), id);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .body(new ByteArrayResource(html.getBytes(StandardCharsets.UTF_8)));
    }

    private NubeNodo archivoVisible(Long id, Long direccionId, CustomUserDetails usuario) {
        if (direccionId == null || usuario == null) {
            return null;
        }
        PermisosEfectivosNube permisos = nubePermisoService.efectivos(direccionId, usuario.getRoles());
        if (!permisos.ver()) {
            return null;
        }
        NubeNodo archivo = nubeNodoService.obtenerNodo(id).orElse(null);
        if (archivo == null || archivo.getTipo() != TipoNodo.ARCHIVO
                || archivo.getDireccion() == null || !direccionId.equals(archivo.getDireccion().getId())
                || archivo.getFechaEliminacion() != null) {
            return null;
        }
        if (permisos.verTodos()) {
            return archivo;
        }
        if (nubeAccesoService.nivelEfectivo(id, usuario.getId(), direccionId).isEmpty()) {
            return null;
        }
        return archivo;
    }

    private static String escapar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static Long direccionId(HttpSession session) {
        Object raw = session.getAttribute("SESSION_DIRECCION_ID");
        return raw instanceof Long id ? id : null;
    }
}
