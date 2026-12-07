package com.chavescr.nexa.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.ContactoNube;
import com.chavescr.nexa.dto.EnlaceDescargaNube;
import com.chavescr.nexa.entity.ContactoExterno;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.ContactoExternoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class NubeEnvioService {

    private final NubeNodoService nubeNodoService;
    private final UsuarioRepository usuarios;
    private final ContactoExternoRepository contactosExternos;

    public NubeEnvioService(NubeNodoService nubeNodoService, UsuarioRepository usuarios,
            ContactoExternoRepository contactosExternos) {
        this.nubeNodoService = nubeNodoService;
        this.usuarios = usuarios;
        this.contactosExternos = contactosExternos;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<ContactoNube> listarContactos(Long direccionId) {
        List<ContactoNube> lista = new ArrayList<>();
        for (Usuario u : usuarios.findActivosByDireccionId(direccionId)) {
            agregar(lista, "usuario:" + u.getId(), u.getNombre(), RolVista.etiqueta(RolVista.principal(u)),
                    u.getEmail(), u.getTelefono());
        }
        for (ContactoExterno c : contactosExternos.findByDireccionIdAndActivoTrueOrderByNombreAsc(direccionId)) {
            agregar(lista, "externo:" + c.getId(), c.getNombre(), "Contacto externo", c.getEmail(), c.getTelefono());
        }
        lista.sort(Comparator.comparing(ContactoNube::etiqueta, String.CASE_INSENSITIVE_ORDER));
        return lista;
    }

    /**
     * Arma un enlace de WhatsApp o de correo. No envía el mensaje: lo abre el programa del usuario.
     * El enlace de descarga firmado en R2 dura 24 horas.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public String preparar(Long direccionId, Long archivoId, String medio, String tipo, String destino) {
        if (!"system".equals(tipo) && !"manual".equals(tipo)) {
            throw new IllegalArgumentException("El destinatario no es válido");
        }
        Canal canal = "system".equals(tipo) ? canalDeContacto(direccionId, destino) : new Canal(destino, destino);
        String medioNormalizado = medio == null ? "" : medio.trim().toLowerCase(Locale.ROOT);
        if ("whatsapp".equals(medioNormalizado)) {
            if ("system".equals(tipo) && enBlanco(canal.telefono())) {
                throw new IllegalArgumentException("Ese contacto no tiene teléfono");
            }
            String numero = digitosWhatsapp(canal.telefono());
            EnlaceDescargaNube enlace = nubeNodoService.enlaceEnvio(archivoId, direccionId);
            String texto = texto(enlace);
            return "https://wa.me/" + numero + "?text=" + codificar(texto);
        }
        if ("email".equals(medioNormalizado)) {
            if ("system".equals(tipo) && enBlanco(canal.correo())) {
                throw new IllegalArgumentException("Ese contacto no tiene correo");
            }
            exigirCorreo(canal.correo());
            EnlaceDescargaNube enlace = nubeNodoService.enlaceEnvio(archivoId, direccionId);
            String asunto = "Archivo: " + enlace.nombre();
            return "mailto:" + canal.correo().trim() + "?subject=" + codificar(asunto) + "&body="
                    + codificar(texto(enlace));
        }
        throw new IllegalArgumentException("El medio de envío no es válido");
    }

    private static String texto(EnlaceDescargaNube enlace) {
        return "Te comparto el archivo «" + enlace.nombre()
                + "». El enlace de descarga vence en 24 horas:\n" + enlace.url();
    }

    private Canal canalDeContacto(Long direccionId, String destino) {
        if (destino == null || !destino.contains(":")) {
            throw new IllegalArgumentException("Selecciona un contacto");
        }
        int sep = destino.indexOf(':');
        String tipo = destino.substring(0, sep);
        long id;
        try {
            id = Long.parseLong(destino.substring(sep + 1));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Selecciona un contacto");
        }
        return switch (tipo) {
            case "usuario" -> usuarios.findActivosByDireccionId(direccionId).stream()
                    .filter(u -> u.getId().equals(id))
                    .findFirst()
                    .map(u -> new Canal(u.getEmail(), u.getTelefono()))
                    .orElseThrow(() -> new IllegalArgumentException("Selecciona un contacto"));
            case "externo" -> contactosExternos.findByIdAndDireccionId(id, direccionId)
                    .filter(c -> Boolean.TRUE.equals(c.getActivo()))
                    .map(c -> new Canal(c.getEmail(), c.getTelefono()))
                    .orElseThrow(() -> new IllegalArgumentException("Selecciona un contacto"));
            default -> throw new IllegalArgumentException("Selecciona un contacto");
        };
    }

    private static void agregar(List<ContactoNube> lista, String id, String nombre, String categoria, String correo,
            String telefono) {
        if (enBlanco(nombre) || (enBlanco(correo) && enBlanco(telefono))) {
            return;
        }
        String detalle = !enBlanco(categoria) ? nombre.trim() + " (" + categoria + ")" : nombre.trim();
        lista.add(new ContactoNube(id, detalle));
    }

    private static String digitosWhatsapp(String telefono) {
        if (enBlanco(telefono)) {
            throw new IllegalArgumentException("Ingresa un número de WhatsApp válido");
        }
        String digitos = telefono.replaceAll("\\D", "");
        if (digitos.length() == 8) {
            digitos = "506" + digitos;
        }
        if (digitos.length() < 8 || digitos.length() > 15) {
            throw new IllegalArgumentException("Ingresa un número de WhatsApp válido");
        }
        return digitos;
    }

    private static void exigirCorreo(String correo) {
        if (enBlanco(correo)) {
            throw new IllegalArgumentException("Ingresa un correo válido");
        }
        String limpio = correo.trim();
        int arroba = limpio.indexOf('@');
        if (arroba <= 0 || arroba != limpio.lastIndexOf('@') || limpio.contains(" ")
                || limpio.contains("\r") || limpio.contains("\n")) {
            throw new IllegalArgumentException("Ingresa un correo válido");
        }
        String dominio = limpio.substring(arroba + 1);
        int punto = dominio.lastIndexOf('.');
        if (punto <= 0 || punto >= dominio.length() - 1) {
            throw new IllegalArgumentException("Ingresa un correo válido");
        }
    }

    private static String codificar(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean enBlanco(String valor) {
        return valor == null || valor.isBlank();
    }

    private record Canal(String correo, String telefono) {
    }
}
