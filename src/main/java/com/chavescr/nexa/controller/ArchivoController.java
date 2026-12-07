package com.chavescr.nexa.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import com.chavescr.nexa.security.CustomUserDetails;

import jakarta.servlet.http.HttpSession;

/**
 * Compatibilidad para enlaces previos bajo {@code /archivos/*}.
 * Delega en {@link NubeArchivoController} aplicando tenencia por dirección, permisos por rol y R2.
 */
@Controller
@RequestMapping("/archivos")
public class ArchivoController {

    @Autowired
    private NubeArchivoController nubeArchivoController;

    @GetMapping("/preview/{id}")
    public ResponseEntity<?> previewArchivo(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        return nubeArchivoController.preview(id, usuario, session);
    }

    @GetMapping("/ver/{id}")
    public ResponseEntity<?> verArchivo(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        return nubeArchivoController.ver(id, usuario, session);
    }

    @GetMapping("/descargar/{id}")
    public ResponseEntity<?> descargarArchivo(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails usuario, HttpSession session) {
        return nubeArchivoController.descargar(id, usuario, session);
    }
}
