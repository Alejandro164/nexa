package com.chavescr.nexa.controller;

import java.net.URI;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.chavescr.nexa.dto.CupoNube;
import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.NubeNodoAcceso.NivelAcceso;
import com.chavescr.nexa.entity.TipoNodo;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.security.CustomUserDetails;
import com.chavescr.nexa.service.DisposicionContenido;
import com.chavescr.nexa.service.NubeAccesoService;
import com.chavescr.nexa.service.NubeEnvioService;
import com.chavescr.nexa.service.NubeNodoService;
import com.chavescr.nexa.service.NubePermisoService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/nube-nexa")
public class NubeController {

    @Autowired
    private NubeNodoService nubeNodoService;

    @Autowired
    private NubeAccesoService nubeAccesoService;

    @Autowired
    private NubeEnvioService nubeEnvioService;

    @Autowired
    private NubePermisoService nubePermisoService;

    @ModelAttribute
    public void poblarPermisosYCupo(@AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, Model model) {
        Long direccionId = direccionOpcional(session);
        PermisosEfectivosNube permisos = permisosDe(direccionId, usuario);
        model.addAttribute("verTodosNube", permisos.verTodos());
        model.addAttribute("tieneVistaRaizNube", direccionId != null && tieneVistaRaiz(direccionId, usuario, permisos));
        model.addAttribute("puedeSubirNube", permisos.subir());
        model.addAttribute("puedeModificarNube", permisos.modificar());
        model.addAttribute("puedeEliminarNube", permisos.eliminar());
        model.addAttribute("puedeCompartirNube", permisos.compartir());
        model.addAttribute("puedeConfigurarPermisosNube", puedeConfigurarPermisos(usuario));
        model.addAttribute("almacenNubeConfigurado", nubeNodoService.almacenConfigurado());
        model.addAttribute("cupoNube", direccionId != null ? nubeNodoService.cupo(direccionId) : null);
        model.addAttribute("maxBytesNube", nubeNodoService.tamanoMaximoArchivo());
    }

    @GetMapping("")
    public String inicio(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestHeader(value = "HX-History-Restore-Request", required = false) boolean historyRestore,
            @RequestHeader(value = "HX-Target", required = false) String hxTarget,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!tieneVistaRaiz(direccionId, usuario, permisos)) {
            if (htmxRequest && !historyRestore) {
                response.setHeader("HX-Push-Url", urlConContexto(request, "/nube-nexa/compartidos"));
                poblarCompartidos(model, direccionId, usuario, permisos);
                return resolverVista(true, false, hxTarget);
            }
            return "redirect:/nube-nexa/compartidos";
        }
        poblarModeloRaiz(model, direccionId, usuario, permisos);
        return resolverVista(htmxRequest, historyRestore, hxTarget);
    }

    @GetMapping("/carpeta/{id}")
    public String verCarpeta(@PathVariable Long id,
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestHeader(value = "HX-History-Restore-Request", required = false) boolean historyRestore,
            @RequestHeader(value = "HX-Target", required = false) String hxTarget,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            poblarCarpeta(id, model, direccionId, usuario, permisos);
            return resolverVista(htmxRequest, historyRestore, hxTarget);
        } catch (IllegalArgumentException e) {
            boolean raizDisponible = tieneVistaRaiz(direccionId, usuario, permisos);
            String respaldo = raizDisponible ? "/nube-nexa" : "/nube-nexa/compartidos";
            if (!htmxRequest || historyRestore) {
                return "redirect:" + respaldo;
            }
            if (response != null) {
                notificarError(response, e.getMessage());
                response.setHeader("HX-Push-Url", urlConContexto(request, respaldo));
            }
            if (raizDisponible) {
                poblarModeloRaiz(model, direccionId, usuario, permisos);
            } else {
                poblarCompartidos(model, direccionId, usuario, permisos);
            }
            return resolverVista(true, false, hxTarget);
        }
    }

    @PostMapping("/crear-carpeta")
    public String crearCarpeta(@RequestParam String nombre, @RequestParam(required = false) Long padreId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirSubir(padreId, direccionId, usuario, permisos);
            nubeNodoService.crearCarpeta(nombre, padreId, usuarioId(usuario), direccionId);
        } catch (AccessDeniedException e) {
            notificarError(response, e.getMessage());
            return padreId != null ? refrescarCarpeta(padreId, model, direccionId, usuario, permisos, response)
                    : vistaInicial(model, direccionId, usuario, permisos);
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
            return padreId != null ? refrescarCarpeta(padreId, model, direccionId, usuario, permisos, response)
                    : vistaInicial(model, direccionId, usuario, permisos);
        }
        return padreId != null ? refrescarCarpeta(padreId, model, direccionId, usuario, permisos, null)
                : vistaInicial(model, direccionId, usuario, permisos);
    }

    @PostMapping("/subir-url")
    @ResponseBody
    public ResponseEntity<?> subirUrl(@RequestParam String nombre,
            @RequestParam(required = false) String contentType, @RequestParam long tamano,
            @RequestParam(required = false) Long padreId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirSubir(padreId, direccionId, usuario, permisos);
            return ResponseEntity.ok(nubeNodoService.prepararSubida(nombre, contentType, tamano, padreId, direccionId));
        } catch (AccessDeniedException e) {
            notificarError(response, e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("mensaje", e.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            notificarError(response, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("mensaje", e.getMessage()));
        }
    }

    @PostMapping("/confirmar-subida")
    public String confirmarSubida(@RequestParam String clave, @RequestParam String nombre, @RequestParam long tamano,
            @RequestParam(required = false) Long padreId,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirSubir(padreId, direccionId, usuario, permisos);
            nubeNodoService.confirmarSubida(clave, nombre, tamano, padreId, direccionId, usuarioId(usuario));
        } catch (AccessDeniedException e) {
            notificarError(response, e.getMessage());
            return padreId != null ? refrescarCarpeta(padreId, model, direccionId, usuario, permisos, response)
                    : vistaInicial(model, direccionId, usuario, permisos);
        } catch (IllegalArgumentException | IllegalStateException e) {
            notificarError(response, e.getMessage());
        } catch (Exception e) {
            notificarError(response, "No se pudo subir el archivo.");
        }
        if (padreId == null) {
            return vistaInicial(model, direccionId, usuario, permisos);
        }
        try {
            return refrescarCarpeta(padreId, model, direccionId, usuario, permisos, response);
        } catch (RuntimeException e) {
            return vistaInicial(model, direccionId, usuario, permisos);
        }
    }

    @GetMapping("/descargar/{id}")
    public ResponseEntity<?> descargarArchivo(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!puedeVerNodo(id, direccionId, usuario, permisos)) {
            return ResponseEntity.notFound().build();
        }
        return redirigirOServirArchivo(id, direccionId, true);
    }

    @GetMapping("/descargar-carpeta/{id}")
    public ResponseEntity<StreamingResponseBody> descargarCarpeta(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!puedeVerNodo(id, direccionId, usuario, permisos)) {
            return ResponseEntity.notFound().build();
        }
        NubeNodo carpeta = nodoDeDireccion(id, direccionId);
        if (carpeta.getTipo() != TipoNodo.CARPETA) {
            throw new IllegalArgumentException("El nodo no es una carpeta");
        }
        StreamingResponseBody stream = out -> {
            try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(out)) {
                nubeNodoService.agregarAlZip(carpeta, carpeta.getNombre() + "/", zos, direccionId);
            }
        };
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        DisposicionContenido.adjunto(carpeta.getNombre() + ".zip"))
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(stream);
    }

    @PostMapping("/renombrar")
    public String renombrar(@RequestParam Long id, @RequestParam String nuevoNombre,
            @RequestParam(required = false) Long padreId,
            @RequestParam(required = false) String vista,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirModificar(id, direccionId, usuario, permisos);
            nubeNodoService.renombrarNodo(id, nuevoNombre, direccionId);
        } catch (AccessDeniedException e) {
            notificarError(response, "No tienes permiso para modificar este elemento");
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        }
        return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, null);
    }

    @DeleteMapping("/{id}")
    public String eliminar(@PathVariable Long id, @RequestParam(required = false) Long padreId,
            @RequestParam(required = false) String vista,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirEliminar(id, direccionId, usuario, permisos);
            nubeNodoService.eliminarNodo(id, direccionId);
        } catch (AccessDeniedException e) {
            notificarError(response, "No tienes permiso para eliminar este elemento");
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        }
        return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, null);
    }

    @GetMapping("/papelera")
    public String papelera(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestHeader(value = "HX-History-Restore-Request", required = false) boolean historyRestore,
            @RequestHeader(value = "HX-Target", required = false) String hxTarget,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        poblarPapelera(model, direccionId, usuario, permisos);
        return resolverVista(htmxRequest, historyRestore, hxTarget);
    }

    @PostMapping("/restaurar/{id}")
    public String restaurar(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!puedeVerPapelera(id, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para restaurar este elemento");
        }
        nubeNodoService.restaurarNodo(id, direccionId);
        poblarPapelera(model, direccionId, usuario, permisos);
        return "nube/index :: nube-content-area";
    }

    @DeleteMapping("/papelera/{id}")
    public String eliminarDefinitivamente(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!puedeVerPapelera(id, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para eliminar este elemento");
        }
        nubeNodoService.eliminarNodoDefinitivamente(id, direccionId);
        poblarPapelera(model, direccionId, usuario, permisos);
        return "nube/index :: nube-content-area";
    }

    @GetMapping("/buscar")
    public String buscar(@RequestParam(required = false) String q, @RequestParam(required = false) Long padreId,
            @AuthenticationPrincipal CustomUserDetails usuario, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        String texto = q == null ? "" : q.trim();
        List<NubeNodo> nodos;
        if (texto.isEmpty()) {
            if (padreId != null && puedeVerNodo(padreId, direccionId, usuario, permisos)) {
                nodoDeDireccion(padreId, direccionId);
                nodos = nubeNodoService.obtenerNodosPorPadre(direccionId, padreId);
                model.addAttribute("carpetaActual", nubeNodoService.obtenerNodo(padreId).orElse(null));
            } else if (padreId == null && permisos.verTodos()) {
                nodos = nubeNodoService.obtenerNodosRaiz(direccionId);
                model.addAttribute("carpetaActual", null);
            } else if (padreId == null && tieneVistaRaiz(direccionId, usuario, permisos)) {
                nodos = nubeNodoService.obtenerNodosRaizDePropietario(direccionId, usuarioId(usuario));
                model.addAttribute("carpetaActual", null);
            } else {
                nodos = List.of();
                model.addAttribute("carpetaActual", null);
            }
            model.addAttribute("vistaBusqueda", false);
        } else {
            nodos = nubeNodoService.buscar(direccionId, texto);
            model.addAttribute("carpetaActual", null);
            model.addAttribute("vistaBusqueda", true);
        }
        nodos = visibles(nodos, direccionId, usuario, permisos);
        model.addAttribute("carpetas", porTipo(nodos, "CARPETA"));
        model.addAttribute("archivos", porTipo(nodos, "ARCHIVO"));
        model.addAttribute("idsEditables", idsConEdicion(nodos, permisos));
        model.addAttribute("q", texto);
        return "nube/index :: nube-lista";
    }

    @GetMapping("/contactos")
    public String contactos(@AuthenticationPrincipal CustomUserDetails usuario, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!permisos.compartir()) {
            throw new AccessDeniedException("No tienes permiso para enviar archivos");
        }
        model.addAttribute("contactos", nubeEnvioService.listarContactos(direccionId));
        return "nube/modal-enviar :: opciones";
    }

    @PostMapping("/preparar-envio")
    @ResponseBody
    public ResponseEntity<?> prepararEnvio(@RequestParam Long id, @RequestParam String medio,
            @RequestParam String tipo, @RequestParam(required = false) String destino,
            @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!permisos.compartir() || !puedeVerNodo(id, direccionId, usuario, permisos)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("mensaje", "No tienes permiso para enviar este archivo"));
        }
        try {
            String abrir = nubeEnvioService.preparar(direccionId, id, medio, tipo, destino);
            return ResponseEntity.ok(Map.of("abrir", abrir));
        } catch (IllegalArgumentException | IllegalStateException e) {
            notificarError(response, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("mensaje", e.getMessage()));
        }
    }

    @GetMapping("/compartidos")
    public String compartidos(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestHeader(value = "HX-History-Restore-Request", required = false) boolean historyRestore,
            @RequestHeader(value = "HX-Target", required = false) String hxTarget,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        poblarCompartidos(model, direccionId, usuario, permisos);
        return resolverVista(htmxRequest, historyRestore, hxTarget);
    }

    @GetMapping("/compartir/{id}")
    public String compartirModal(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirCompartir(id, direccionId, usuario, permisos);
            return vistaCompartir(id, model, direccionId, usuario, null);
        } catch (AccessDeniedException e) {
            return modalVacio(response, "No tienes permiso para compartir este elemento");
        } catch (IllegalArgumentException e) {
            return modalVacio(response, e.getMessage());
        }
    }

    @PostMapping("/compartir")
    public String compartir(@RequestParam Long nodoId,
            @RequestParam(name = "usuarioIds", required = false) List<Long> usuarioIds,
            @RequestParam(name = "todos", defaultValue = "false") boolean todos,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirCompartir(nodoId, direccionId, usuario, permisos);
            int cantidad = nubeAccesoService.compartir(nodoId, usuarioIds, todos, NivelAcceso.LECTOR,
                    direccionId, usuarioId(usuario));
            return vistaCompartir(nodoId, model, direccionId, usuario, cantidad);
        } catch (AccessDeniedException e) {
            return modalVacio(response, "No tienes permiso para compartir este elemento");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
            try {
                return vistaCompartir(nodoId, model, direccionId, usuario, null);
            } catch (IllegalArgumentException ausente) {
                return modalVacio(response, ausente.getMessage());
            }
        }
    }

    @DeleteMapping("/acceso/{id}")
    public String revocarAcceso(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        if (!permisos.compartir()) {
            return modalVacio(response, "No tienes permiso para gestionar accesos");
        }
        try {
            Long nodoId = nubeAccesoService.nodoIdDeAcceso(id, direccionId);
            exigirCompartir(nodoId, direccionId, usuario, permisos);
            nubeAccesoService.revocar(id, direccionId);
            return vistaCompartir(nodoId, model, direccionId, usuario, null);
        } catch (AccessDeniedException e) {
            return modalVacio(response, "No tienes permiso para gestionar accesos");
        } catch (IllegalArgumentException e) {
            return modalVacio(response, e.getMessage());
        }
    }

    @GetMapping("/recientes")
    public String recientes(
            @RequestHeader(value = "HX-Request", required = false) boolean htmxRequest,
            @RequestHeader(value = "HX-History-Restore-Request", required = false) boolean historyRestore,
            @RequestHeader(value = "HX-Target", required = false) String hxTarget,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        poblarRecientes(model, direccionId, usuario, permisos);
        return resolverVista(htmxRequest, historyRestore, hxTarget);
    }

    @PostMapping("/registrar-acceso/{id}")
    @ResponseBody
    public void registrarAcceso(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails usuario,
            HttpSession session) {
        Long direccionId = direccionOpcional(session);
        if (direccionId == null) {
            return;
        }
        PermisosEfectivosNube permisos = permisosDe(direccionId, usuario);
        if (puedeVerNodo(id, direccionId, usuario, permisos)) {
            nubeNodoService.registrarAcceso(id);
        }
    }

    @GetMapping("/mover/{id}")
    public String moverSelector(@PathVariable Long id, @RequestParam(required = false) Long destinoId,
            @RequestParam(required = false) Long padreId,
            @RequestParam(required = false) String vista,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        exigirModificar(id, direccionId, usuario, permisos);
        NubeNodo nodo = nodoDeDireccion(id, direccionId);
        if (destinoId != null && !puedeVerNodo(destinoId, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para mover a esa carpeta");
        }
        List<NubeNodo> ruta = destinoId != null ? nubeNodoService.obtenerRutaBreadcrumb(destinoId) : List.of();
        if (!permisos.verTodos()) {
            ruta = nubeAccesoService.rutaVisible(ruta, usuarioId(usuario));
        }
        List<NubeNodo> carpetas = (!permisos.verTodos() && destinoId == null)
                ? nubeNodoService.obtenerCarpetasDestinoIniciales(direccionId, usuarioId(usuario), id)
                : visibles(nubeNodoService.obtenerCarpetasParaMover(direccionId, destinoId, id),
                        direccionId, usuario, permisos);
        boolean permiteMoverARaiz = permisos.verTodos() || esPropietarioDirecto(nodo, usuarioId(usuario));
        model.addAttribute("nodo", nodo);
        model.addAttribute("destinoId", destinoId);
        model.addAttribute("padreId", padreId);
        model.addAttribute("vista", vista);
        model.addAttribute("permiteMoverARaiz", permiteMoverARaiz);
        model.addAttribute("breadcrumbsDestino", ruta);
        model.addAttribute("carpetasDestino", carpetas);
        return "nube/mover-modal :: modal-content";
    }

    @PostMapping("/mover")
    public String mover(@RequestParam Long id, @RequestParam(required = false) Long destinoId,
            @RequestParam(required = false) Long padreId,
            @RequestParam(required = false) String vista,
            @AuthenticationPrincipal CustomUserDetails usuario,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        try {
            exigirModificar(id, direccionId, usuario, permisos);
            NubeNodo nodo = nodoDeDireccion(id, direccionId);
            if (destinoId == null && !permisos.verTodos() && !esPropietarioDirecto(nodo, usuarioId(usuario))) {
                throw new IllegalArgumentException("Solo puedes mover este elemento dentro de una carpeta que puedes ver");
            }
            if (destinoId != null && !puedeVerNodo(destinoId, direccionId, usuario, permisos)) {
                throw new AccessDeniedException("No tienes permiso para mover a esa carpeta");
            }
            nubeNodoService.moverNodo(id, destinoId, direccionId);
        } catch (AccessDeniedException e) {
            notificarError(response, "No tienes permiso para mover este elemento");
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
            return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, response);
        }
        return refrescarVista(padreId, vista, model, direccionId, usuario, permisos, null);
    }

    @PostMapping("/descripcion")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> actualizarDescripcion(@RequestParam Long id,
            @RequestParam(required = false) String descripcion,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PermisosEfectivosNube permisos = exigirVer(direccionId, usuario);
        nodoDeDireccion(id, direccionId);
        if (!puedeModificarNodo(id, direccionId, usuario, permisos)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("mensaje", "No tienes permiso para editar este elemento"));
        }
        try {
            nubeNodoService.actualizarDescripcion(id, descripcion, direccionId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("mensaje", e.getMessage()));
        }
        String guardada = descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null;
        Map<String, Object> m = new HashMap<>();
        m.put("descripcion", guardada);
        return ResponseEntity.ok(m);
    }

    // ── Helpers de vista ──────────────────────────────────────────────────────

    private String modalVacio(HttpServletResponse response, String mensaje) {
        notificarError(response, mensaje);
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        response.setHeader("HX-Reswap", "none");
        return "nube/compartir-modal :: vacio";
    }

    private String vistaCompartir(Long nodoId, Model model, Long direccionId, CustomUserDetails usuario,
            Integer guardados) {
        NubeNodo nodo = nodoDeDireccion(nodoId, direccionId);
        model.addAttribute("nodo", nodo);
        List<Usuario> destinatarios = nubeAccesoService.destinatarios(direccionId, usuarioId(usuario));
        model.addAttribute("destinatarios", destinatarios);
        model.addAttribute("idsSinVerNube", nubeAccesoService.idsSinVerNube(destinatarios, direccionId));
        model.addAttribute("accesos", nubeAccesoService.listarDeNodo(nodoId, direccionId));
        model.addAttribute("guardados", guardados);
        return "nube/compartir-modal :: modal-content";
    }

    private void poblarCarpeta(Long id, Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        NubeNodo carpetaActual = nodoDeDireccion(id, direccionId);
        if (carpetaActual.getTipo() != TipoNodo.CARPETA || carpetaActual.getFechaEliminacion() != null
                || !puedeVerNodo(id, direccionId, usuario, permisos)) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        nubeNodoService.registrarAcceso(id);
        List<NubeNodo> nodos = nubeNodoService.obtenerNodosPorPadre(direccionId, id);
        List<NubeNodo> ruta = nubeNodoService.obtenerRutaBreadcrumb(id);
        if (!permisos.verTodos()) {
            ruta = nubeAccesoService.rutaVisible(ruta, usuarioId(usuario));
        }
        model.addAttribute("carpetas", porTipo(nodos, "CARPETA"));
        model.addAttribute("archivos", porTipo(nodos, "ARCHIVO"));
        model.addAttribute("carpetaActual", carpetaActual);
        model.addAttribute("breadcrumbs", ruta);
        model.addAttribute("idsEditables", idsConEdicion(nodos, permisos));
        model.addAttribute("vistaPapelera", false);
        model.addAttribute("vistaRecientes", false);
        model.addAttribute("vistaCompartidos", false);
        ponerCupo(model, direccionId);
    }

    private String refrescarCarpeta(Long id, Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos, HttpServletResponse response) {
        try {
            poblarCarpeta(id, model, direccionId, usuario, permisos);
            return "nube/index :: nube-content-area";
        } catch (IllegalArgumentException e) {
            if (response != null) {
                notificarError(response, e.getMessage());
            }
            return vistaInicial(model, direccionId, usuario, permisos);
        }
    }

    private void poblarPapelera(Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.eliminar()) {
            throw new AccessDeniedException("No tienes permiso para ver la papelera");
        }
        List<NubeNodo> items = nubeNodoService.obtenerPapelera(direccionId).stream()
                .filter(item -> puedeVerPapelera(item.getId(), direccionId, usuario, permisos))
                .toList();
        model.addAttribute("papeleraItems", items);
        model.addAttribute("vistaPapelera", true);
        model.addAttribute("vistaRecientes", false);
        model.addAttribute("vistaCompartidos", false);
        model.addAttribute("carpetas", List.of());
        model.addAttribute("archivos", List.of());
        model.addAttribute("carpetaActual", null);
        model.addAttribute("idsEditables", Set.of());
        ponerCupo(model, direccionId);
    }

    private void poblarRecientes(Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        List<NubeNodo> items = visibles(nubeNodoService.obtenerRecientes(direccionId), direccionId, usuario, permisos);
        model.addAttribute("recientesItems", items);
        model.addAttribute("vistaRecientes", true);
        model.addAttribute("vistaPapelera", false);
        model.addAttribute("vistaCompartidos", false);
        model.addAttribute("carpetas", List.of());
        model.addAttribute("archivos", List.of());
        model.addAttribute("carpetaActual", null);
        model.addAttribute("idsEditables", idsConEdicion(items, permisos));
        ponerCupo(model, direccionId);
    }

    private String refrescarVista(Long padreId, String vista, Model model, Long direccionId,
            CustomUserDetails usuario, PermisosEfectivosNube permisos, HttpServletResponse response) {
        if (padreId != null) {
            return refrescarCarpeta(padreId, model, direccionId, usuario, permisos, response);
        }
        if ("compartidos".equals(vista)) {
            poblarCompartidos(model, direccionId, usuario, permisos);
            return "nube/index :: nube-content-area";
        }
        if ("recientes".equals(vista)) {
            poblarRecientes(model, direccionId, usuario, permisos);
            return "nube/index :: nube-content-area";
        }
        return vistaInicial(model, direccionId, usuario, permisos);
    }

    private void poblarModeloRaiz(Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        List<NubeNodo> nodos = permisos.verTodos()
                ? nubeNodoService.obtenerNodosRaiz(direccionId)
                : nubeNodoService.obtenerNodosRaizDePropietario(direccionId, usuarioId(usuario));
        model.addAttribute("carpetas", porTipo(nodos, "CARPETA"));
        model.addAttribute("archivos", porTipo(nodos, "ARCHIVO"));
        model.addAttribute("carpetaActual", null);
        model.addAttribute("idsEditables", idsConEdicion(nodos, permisos));
        model.addAttribute("vistaPapelera", false);
        model.addAttribute("vistaRecientes", false);
        model.addAttribute("vistaCompartidos", false);
        model.addAttribute("breadcrumbs", List.of());
        model.addAttribute("tieneVistaRaizNube", true);
        ponerCupo(model, direccionId);
    }

    private void poblarCompartidos(Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        model.addAttribute("compartidosItems", nubeAccesoService.listarRecibidos(direccionId, usuarioId(usuario)));
        model.addAttribute("vistaCompartidos", true);
        model.addAttribute("vistaPapelera", false);
        model.addAttribute("vistaRecientes", false);
        model.addAttribute("carpetas", List.of());
        model.addAttribute("archivos", List.of());
        model.addAttribute("carpetaActual", null);
        model.addAttribute("idsEditables", Set.of());
        model.addAttribute("tieneVistaRaizNube", tieneVistaRaiz(direccionId, usuario, permisos));
        ponerCupo(model, direccionId);
    }

    private String vistaInicial(Model model, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (tieneVistaRaiz(direccionId, usuario, permisos)) {
            poblarModeloRaiz(model, direccionId, usuario, permisos);
        } else {
            poblarCompartidos(model, direccionId, usuario, permisos);
        }
        return "nube/index :: nube-content-area";
    }

    private String resolverVista(boolean htmxRequest, boolean historyRestore, String hxTarget) {
        if (htmxRequest && !historyRestore) {
            if ("nube-content-area".equals(hxTarget)) {
                return "nube/index :: nube-content-area";
            }
            return "nube/index :: htmx-content";
        }
        return "nube/index";
    }

    private void ponerCupo(Model model, Long direccionId) {
        CupoNube cupo = direccionId != null ? nubeNodoService.cupo(direccionId) : null;
        model.addAttribute("cupoNube", cupo);
    }

    // ── Helpers de autorización y tenencia ───────────────────────────────────

    private PermisosEfectivosNube permisosDe(Long direccionId, CustomUserDetails usuario) {
        if (usuario == null) {
            return PermisosEfectivosNube.ninguno();
        }
        return nubePermisoService.efectivos(direccionId, usuario.getRoles());
    }

    private PermisosEfectivosNube exigirVer(Long direccionId, CustomUserDetails usuario) {
        PermisosEfectivosNube permisos = permisosDe(direccionId, usuario);
        if (!permisos.ver()) {
            throw new AccessDeniedException("No tienes acceso a Nube Nexa");
        }
        return permisos;
    }

    private boolean tieneVistaRaiz(Long direccionId, CustomUserDetails usuario, PermisosEfectivosNube permisos) {
        if (permisos.verTodos() || permisos.subir()) {
            return true;
        }
        Long uid = usuarioId(usuario);
        return uid != null && nubeNodoService.tieneNodosRaizDePropietario(direccionId, uid);
    }

    private static boolean esPropietarioDirecto(NubeNodo nodo, Long usuarioId) {
        return nodo != null && usuarioId != null && nodo.getPropietario() != null
                && usuarioId.equals(nodo.getPropietario().getId());
    }

    private boolean puedeVerNodo(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.ver() || nodoId == null) {
            return false;
        }
        try {
            NubeNodo nodo = nodoDeDireccion(nodoId, direccionId);
            if (nodo.getFechaEliminacion() != null) {
                return false;
            }
        } catch (RuntimeException e) {
            return false;
        }
        if (permisos.verTodos()) {
            return true;
        }
        return nubeAccesoService.tieneAccesoActivo(nodoId, usuarioId(usuario), direccionId);
    }

    private boolean puedeModificarNodo(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        return permisos.modificar() && puedeVerNodo(nodoId, direccionId, usuario, permisos);
    }

    private boolean puedeVerPapelera(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.eliminar() || nodoId == null) {
            return false;
        }
        try {
            nodoDeDireccion(nodoId, direccionId);
        } catch (RuntimeException e) {
            return false;
        }
        if (permisos.verTodos()) {
            return true;
        }
        Long uid = usuarioId(usuario);
        return uid != null && nubeAccesoService.tieneAccesoEnRuta(nodoId, uid, direccionId);
    }

    private void exigirSubir(Long padreId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.subir()) {
            throw new AccessDeniedException("No tienes permiso para subir archivos o crear carpetas");
        }
        if (padreId == null) {
            return;
        }
        NubeNodo padre = nodoDeDireccion(padreId, direccionId);
        if (padre.getTipo() != TipoNodo.CARPETA || padre.getFechaEliminacion() != null
                || !puedeVerNodo(padreId, direccionId, usuario, permisos)) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
    }

    private void exigirModificar(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!puedeModificarNodo(nodoId, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para modificar este elemento");
        }
    }

    private void exigirEliminar(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.eliminar() || !puedeVerNodo(nodoId, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para eliminar este elemento");
        }
    }

    private void exigirCompartir(Long nodoId, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (!permisos.compartir() || !puedeVerNodo(nodoId, direccionId, usuario, permisos)) {
            throw new AccessDeniedException("No tienes permiso para compartir este elemento");
        }
    }

    private List<NubeNodo> visibles(List<NubeNodo> nodos, Long direccionId, CustomUserDetails usuario,
            PermisosEfectivosNube permisos) {
        if (permisos.verTodos()) {
            return nodos;
        }
        return nodos.stream().filter(nodo -> puedeVerNodo(nodo.getId(), direccionId, usuario, permisos)).toList();
    }

    private Set<Long> idsConEdicion(List<NubeNodo> nodos, PermisosEfectivosNube permisos) {
        if (!permisos.modificar()) {
            return Set.of();
        }
        return nodos.stream().map(NubeNodo::getId).collect(Collectors.toSet());
    }

    private ResponseEntity<?> redirigirOServirArchivo(Long id, Long direccionId, boolean adjunto) {
        NubeNodo archivo = nodoDeDireccion(id, direccionId);
        if (archivo.getTipo() != TipoNodo.ARCHIVO || archivo.getUrlArchivo() == null) {
            return ResponseEntity.notFound().build();
        }
        String prefijo = nubeNodoService.prefijoDe(direccionId);
        if (nubeNodoService.almacenConfigurado() && archivo.getUrlArchivo().startsWith(prefijo + "/")) {
            try {
                String url = nubeNodoService.urlDescarga(id, direccionId, adjunto);
                return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url)).build();
            } catch (IllegalArgumentException e) {
                return ResponseEntity.notFound().build();
            } catch (IllegalStateException e) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .contentType(MediaType.TEXT_PLAIN)
                        .body(e.getMessage());
            }
        }
        Optional<Path> local = nubeNodoService.archivoLocalLegado(archivo.getUrlArchivo());
        if (local.isPresent()) {
            try {
                Resource resource = new UrlResource(local.get().toUri());
                String disposicion = adjunto
                        ? DisposicionContenido.adjunto(archivo.getNombre())
                        : DisposicionContenido.inline(archivo.getNombre());
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, disposicion)
                        .body(resource);
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
        }
        if (!nubeNodoService.almacenConfigurado()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("El almacenamiento en la nube no está configurado.");
        }
        return ResponseEntity.notFound().build();
    }

    private NubeNodo nodoDeDireccion(Long id, Long direccionId) {
        NubeNodo nodo = nubeNodoService.obtenerNodo(id)
                .orElseThrow(() -> new IllegalArgumentException("Elemento no encontrado"));
        if (nodo.getDireccion() == null || !direccionId.equals(nodo.getDireccion().getId())) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        return nodo;
    }

    private static boolean puedeConfigurarPermisos(CustomUserDetails usuario) {
        if (usuario == null || usuario.getRoles() == null) {
            return false;
        }
        return usuario.getRoles().contains("ROLE_ADMIN") || usuario.getRoles().contains("ROLE_DIRECTOR");
    }

    private static Long usuarioId(CustomUserDetails usuario) {
        return usuario != null ? usuario.getId() : null;
    }

    private static Long direccionOpcional(HttpSession session) {
        Object raw = session.getAttribute("SESSION_DIRECCION_ID");
        return raw instanceof Long id ? id : null;
    }

    private static Long requerirDireccion(HttpSession session) {
        Long id = direccionOpcional(session);
        if (id == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }

    private static List<NubeNodo> porTipo(List<NubeNodo> nodos, String tipo) {
        return nodos.stream().filter(n -> tipo.equals(n.getTipo().name())).collect(Collectors.toList());
    }

    private static String urlConContexto(HttpServletRequest request, String ruta) {
        String contexto = request != null && request.getContextPath() != null ? request.getContextPath() : "";
        return contexto + ruta;
    }

    private void notificarError(HttpServletResponse response, String mensaje) {
        if (response == null) {
            return;
        }
        String limpio = escaparJson(mensaje);
        response.setHeader("HX-Trigger", "{\"nubeError\":{\"mensaje\":\"" + limpio + "\"}}");
    }

    private static String escaparJson(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("[\\r\\n]+", " ").trim();
    }
}
