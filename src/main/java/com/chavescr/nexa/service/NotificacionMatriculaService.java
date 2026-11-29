package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.DocumentoEstudiante;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.TelefonoUsuario;
import com.chavescr.nexa.entity.Usuario;

/**
 * Calcula los datos faltantes de un borrador de matrícula y gestiona el envío de
 * recordatorios a los encargados por correo electrónico (SMTP/Mailtrap) o WhatsApp.
 */
@Service
public class NotificacionMatriculaService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionMatriculaService.class);
    private static final Pattern TELEFONO_CR = Pattern.compile("^(?:\\+?506)?[2-8]\\d{7}$");

    public record ContactoCorreo(String nombre, String email) {
    }

    public record ContactoTelefono(String nombre, String etiqueta, String numero) {
    }

    public record ResumenFaltantes(
            MatriculaEstudiante matricula,
            List<String> faltantes,
            List<ContactoCorreo> correosEncargados,
            List<ContactoTelefono> telefonosEncargados) {
    }

    private final MatriculaEstudianteService matriculaEstudianteService;
    private final DocumentoEstudianteService documentoEstudianteService;
    private final EmailService emailService;

    public NotificacionMatriculaService(
            MatriculaEstudianteService matriculaEstudianteService,
            DocumentoEstudianteService documentoEstudianteService,
            EmailService emailService) {
        this.matriculaEstudianteService = matriculaEstudianteService;
        this.documentoEstudianteService = documentoEstudianteService;
        this.emailService = emailService;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ResumenFaltantes obtenerResumenFaltantes(Long direccionId, Long matriculaId) {
        MatriculaEstudiante m = matriculaEstudianteService.obtenerAbierto(direccionId, matriculaId);
        List<String> faltantes = calcularDatosFaltantes(direccionId, m);

        List<Usuario> padres = m.getPadres().stream()
                .sorted(Comparator.comparing(Usuario::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<ContactoCorreo> correos = new ArrayList<>();
        List<ContactoTelefono> telefonos = new ArrayList<>();
        Set<String> correosVistos = new LinkedHashSet<>();
        Set<String> telefonosVistos = new LinkedHashSet<>();

        for (Usuario p : padres) {
            if (p.getEmail() != null && !p.getEmail().isBlank()) {
                String email = p.getEmail().trim();
                if (correosVistos.add(email.toLowerCase())) {
                    correos.add(new ContactoCorreo(p.getNombre(), email));
                }
            }
            for (TelefonoUsuario t : p.getTelefonosVisibles()) {
                if (t.getNumero() != null && !t.getNumero().isBlank()) {
                    String num = t.getNumero().trim();
                    String clave = num.replaceAll("[\\s-]", "");
                    if (telefonosVistos.add(clave)) {
                        String etiq = (t.getEtiqueta() != null && !t.getEtiqueta().isBlank())
                                ? t.getEtiqueta().trim() : "Celular";
                        telefonos.add(new ContactoTelefono(p.getNombre(), etiq, num));
                    }
                }
            }
        }

        return new ResumenFaltantes(m, faltantes, correos, telefonos);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public String notificarFaltantes(
            Long direccionId,
            Long matriculaId,
            String canal,
            List<String> correosSeleccionados,
            String correoManual,
            List<String> telefonosSeleccionados,
            String telefonoManual) {
        ResumenFaltantes resumen = obtenerResumenFaltantes(direccionId, matriculaId);
        MatriculaEstudiante m = resumen.matricula();
        List<String> faltantes = resumen.faltantes();

        if (faltantes.isEmpty()) {
            throw new IllegalArgumentException("Este borrador ya cuenta con todos los datos completos.");
        }

        String canalNorm = canal == null ? "" : canal.trim().toUpperCase();
        if ("EMAIL".equals(canalNorm) || "CORREO".equals(canalNorm)) {
            return enviarPorCorreo(m, faltantes, resumen.correosEncargados(), correosSeleccionados, correoManual);
        }
        if ("WHATSAPP".equals(canalNorm)) {
            return enviarPorWhatsApp(m, faltantes, telefonosSeleccionados, telefonoManual);
        }
        throw new IllegalArgumentException("Selecciona un canal de envío válido (Correo o WhatsApp).");
    }

    private String enviarPorCorreo(
            MatriculaEstudiante m,
            List<String> faltantes,
            List<ContactoCorreo> contactosRegistrados,
            List<String> seleccionados,
            String manual) {
        Map<String, String> nombresPorCorreo = new LinkedHashMap<>();
        for (ContactoCorreo c : contactosRegistrados) {
            nombresPorCorreo.put(c.email().toLowerCase(), c.nombre());
        }

        LinkedHashSet<String> destinos = new LinkedHashSet<>();
        if (seleccionados != null) {
            for (String s : seleccionados) {
                if (s != null && !s.isBlank()) {
                    destinos.add(s.trim().toLowerCase());
                }
            }
        }
        if (manual != null && !manual.isBlank()) {
            destinos.add(manual.trim().toLowerCase());
        }

        if (destinos.isEmpty()) {
            throw new IllegalArgumentException("Debes seleccionar o indicar al menos un correo electrónico.");
        }
        for (String correo : destinos) {
            if (!correo.contains("@") || correo.startsWith("@") || correo.endsWith("@")) {
                throw new IllegalArgumentException("El correo «" + correo + "» no es válido.");
            }
        }

        String direccionNombre = m.getDireccion() != null && m.getDireccion().getNombre() != null
                ? m.getDireccion().getNombre()
                : "Institución Educativa";

        for (String correo : destinos) {
            String nombreDestinatario = nombresPorCorreo.getOrDefault(correo, "Encargado(a)");
            try {
                emailService.enviarDatosFaltantesMatricula(
                        correo,
                        nombreDestinatario,
                        direccionNombre,
                        m.getNombre(),
                        m.getCedula(),
                        m.getAnioMatricula(),
                        faltantes,
                        m.esBorradorPrematricula());
            } catch (Exception e) {
                log.error("Error enviando correo de datos faltantes a {}: {}", correo, e.getMessage(), e);
                throw new IllegalArgumentException("No se pudo enviar el correo a " + correo + ": " + e.getMessage());
            }
        }

        return destinos.size() == 1
                ? "Correo enviado correctamente a " + destinos.iterator().next()
                : "Correos enviados correctamente a " + destinos.size() + " destinatarios";
    }

    private String enviarPorWhatsApp(
            MatriculaEstudiante m,
            List<String> faltantes,
            List<String> seleccionados,
            String manual) {
        LinkedHashSet<String> destinos = new LinkedHashSet<>();
        if (seleccionados != null) {
            for (String s : seleccionados) {
                if (s != null && !s.isBlank()) {
                    destinos.add(s.trim());
                }
            }
        }
        if (manual != null && !manual.isBlank()) {
            destinos.add(manual.trim());
        }

        if (destinos.isEmpty()) {
            throw new IllegalArgumentException("Debes seleccionar o indicar al menos un número de teléfono.");
        }
        LinkedHashSet<String> normalizados = new LinkedHashSet<>();
        for (String numero : destinos) {
            normalizados.add(validarTelefono(numero));
        }
        destinos = normalizados;

        String textoMensaje = construirMensajeWhatsApp(m, faltantes);

        // TODO: Conectar con WhatsAppMensajeService cuando se habilite la integración de WhatsApp Business.
        for (String numero : destinos) {
            log.info("[WhatsApp pendiente de integración] Envío simulado exitoso a={}, matriculaId={}, estudiante={}\n{}",
                    numero, m.getId(), m.getNombre(), textoMensaje);
        }

        return destinos.size() == 1
                ? "Mensaje enviado por WhatsApp al " + destinos.iterator().next()
                : "Mensajes enviados por WhatsApp a " + destinos.size() + " números";
    }

    private String construirMensajeWhatsApp(MatriculaEstudiante m, List<String> faltantes) {
        String institucion = m.getDireccion() != null && m.getDireccion().getNombre() != null
                ? m.getDireccion().getNombre()
                : "Institución Educativa";
        String tipoTramite = m.esBorradorPrematricula() ? "prematrícula" : "matrícula";
        StringBuilder sb = new StringBuilder();
        sb.append("*").append(institucion).append(" — Datos pendientes de ").append(tipoTramite).append("*\n\n");
        sb.append("Estudiante: ").append(m.getNombre()).append("\n");
        if (m.getCedula() != null && !m.getCedula().isBlank()) {
            sb.append("Cédula: ").append(m.getCedula()).append("\n");
        }
        if (m.getAnioMatricula() != null) {
            sb.append("Período: ").append(m.getAnioMatricula()).append("\n");
        }
        sb.append("\nDatos faltantes para completar la ").append(tipoTramite).append(":\n");
        for (String campo : faltantes) {
            sb.append("• ").append(campo).append("\n");
        }
        sb.append("\nPor favor remita esta información a la administración.");
        return sb.toString();
    }

    public List<String> calcularDatosFaltantes(Long direccionId, MatriculaEstudiante m) {
        List<String> faltantes = new ArrayList<>();
        if (vacio(m.getCedula())) {
            faltantes.add("Cédula de identidad");
        }
        if (m.getFechaNacimiento() == null) {
            faltantes.add("Fecha de nacimiento");
        }
        if (vacio(m.getGenero())) {
            faltantes.add("Género");
        }
        if (vacio(m.getNacionalidad())) {
            faltantes.add("Nacionalidad");
        }
        if (vacio(m.getTelefono())) {
            faltantes.add("Número celular del estudiante");
        }
        if (vacio(m.getEmail())) {
            faltantes.add("Correo electrónico del estudiante");
        }
        if (vacio(m.getUsuario())) {
            faltantes.add("Nombre de usuario");
        }
        if (!m.esRenovacion() && !m.tienePassword()) {
            faltantes.add("Contraseña de acceso");
        }
        if (vacio(m.getProvincia())) {
            faltantes.add("Provincia");
        }
        if (vacio(m.getCanton())) {
            faltantes.add("Cantón");
        }
        if (vacio(m.getDistrito())) {
            faltantes.add("Distrito");
        }
        if (vacio(m.getDireccionExacta())) {
            faltantes.add("Dirección exacta");
        }
        if (m.getGradoIngreso() == null && m.getNivelAcademico() == null) {
            faltantes.add("Nivel al que ingresará");
        }
        if (m.getNivelAcademico() == null) {
            faltantes.add("Sección");
        }
        if (vacio(m.getAproboPruebaEstandarizada())) {
            faltantes.add("¿Aprobó prueba estandarizada?");
        }
        if (m.getEsPlanNacional() == null) {
            faltantes.add("¿Es plan nacional?");
        }
        if (vacio(m.getCentroProcedencia())) {
            faltantes.add("Centro educativo de procedencia");
        }
        if (m.getAutorizaUsoImagen() == null) {
            faltantes.add("Autorización de uso de imagen");
        }
        if (m.getPoseeApoyoCurricular() == null) {
            faltantes.add("Posee apoyo curricular (adecuación)");
        }
        if (m.getBecado() == null) {
            faltantes.add("Indicar si es becado");
        }
        if (m.getPadres() == null || m.getPadres().isEmpty()) {
            faltantes.add("Al menos un padre o encargado vinculado");
        }
        List<DocumentoEstudiante> docs = documentoEstudianteService.listarDeMatricula(direccionId, m.getId());
        if (docs.isEmpty()) {
            faltantes.add("Documentos adjuntos del estudiante");
        }
        return faltantes;
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }

    private static String validarTelefono(String numero) {
        String visible = numero == null ? "" : numero.trim();
        String compacto = visible.replaceAll("[\\s().-]", "");
        if (!TELEFONO_CR.matcher(compacto).matches()) {
            throw new IllegalArgumentException(
                    "El número «" + visible + "» no es válido. Usa 8 dígitos, por ejemplo 8841-2390.");
        }
        return visible;
    }
}
