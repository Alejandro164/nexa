package com.chavescr.nexa.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.DocumentoEstudiante;
import com.chavescr.nexa.entity.EstadoMatricula;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.DocumentoEstudianteRepository;
import com.chavescr.nexa.repository.MatriculaEstudianteRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class DocumentoEstudianteService {

    private static final Logger log = LoggerFactory.getLogger(DocumentoEstudianteService.class);
    private static final String MODULO_CARPETA = "estudiantes-documentos";

    public record ArchivoDescarga(DocumentoEstudiante documento, Path rutaFisica, String contentType) {
    }

    private final DocumentoEstudianteRepository documentoRepository;
    private final DireccionRepository direccionRepository;
    private final MatriculaEstudianteRepository matriculaRepository;
    private final UsuarioRepository usuarioRepository;
    private final AlmacenamientoService almacenamientoService;

    public DocumentoEstudianteService(
            DocumentoEstudianteRepository documentoRepository,
            DireccionRepository direccionRepository,
            MatriculaEstudianteRepository matriculaRepository,
            UsuarioRepository usuarioRepository,
            AlmacenamientoService almacenamientoService) {
        this.documentoRepository = documentoRepository;
        this.direccionRepository = direccionRepository;
        this.matriculaRepository = matriculaRepository;
        this.usuarioRepository = usuarioRepository;
        this.almacenamientoService = almacenamientoService;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<DocumentoEstudiante> listarDeMatricula(Long direccionId, Long matriculaId) {
        MatriculaEstudiante m = obtenerMatriculaAbierta(direccionId, matriculaId);
        if (m.getEstudiante() != null) {
            return documentoRepository.findByMatriculaOrEstudianteAndDireccionId(
                    matriculaId, m.getEstudiante().getId(), direccionId);
        }
        return documentoRepository.findByMatriculaIdAndDireccionIdOrderByFechaCreacionDesc(matriculaId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<DocumentoEstudiante> listarDeEstudiante(Long direccionId, Long estudianteId) {
        obtenerEstudianteDeDireccion(direccionId, estudianteId);
        return documentoRepository.findByEstudianteIdAndDireccionIdOrderByFechaCreacionDesc(estudianteId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<DocumentoEstudiante> listarPorIds(Long direccionId, List<Long> documentoIds) {
        if (direccionId == null || documentoIds == null || documentoIds.isEmpty()) {
            return List.of();
        }
        List<DocumentoEstudiante> encontrados = new java.util.ArrayList<>();
        for (Long docId : documentoIds) {
            if (docId == null) {
                continue;
            }
            documentoRepository.findByIdAndDireccionId(docId, direccionId).ifPresent(encontrados::add);
        }
        return encontrados;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<DocumentoEstudiante> listarDeEstudianteEnDireccionOpcional(Long direccionId, Long estudianteId) {
        return documentoRepository.findByEstudianteIdAndDireccionIdOrderByFechaCreacionDesc(estudianteId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public long contarDeMatricula(Long direccionId, Long matriculaId) {
        return documentoRepository.countByMatriculaIdAndDireccionId(matriculaId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public long contarDeEstudiante(Long direccionId, Long estudianteId) {
        return documentoRepository.countByEstudianteIdAndDireccionId(estudianteId, direccionId);
    }

    @Transactional(rollbackFor = Exception.class)
    public DocumentoEstudiante subirTemporal(Long direccionId, String nombre, MultipartFile archivo) {
        Direccion direccion = obtenerDireccion(direccionId);
        return guardarNuevo(direccion, null, null, nombre, archivo, "pendientes");
    }

    @Transactional(rollbackFor = Exception.class)
    public DocumentoEstudiante subirParaMatricula(Long direccionId, Long matriculaId,
            String nombre, MultipartFile archivo) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante matricula = obtenerMatriculaAbierta(direccionId, matriculaId);
        return guardarNuevo(direccion, matricula, null, nombre, archivo, "matricula-" + matricula.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public DocumentoEstudiante subirParaEstudiante(Long direccionId, Long estudianteId,
            String nombre, MultipartFile archivo) {
        Direccion direccion = obtenerDireccion(direccionId);
        Usuario estudiante = obtenerEstudianteDeDireccion(direccionId, estudianteId);
        return guardarNuevo(direccion, null, estudiante, nombre, archivo, "estudiante-" + estudiante.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void vincularAMatricula(Long direccionId, Long matriculaId, List<Long> documentoIds) {
        if (documentoIds == null || documentoIds.isEmpty()) {
            return;
        }
        MatriculaEstudiante matricula = matriculaRepository.findByIdAndDireccionId(matriculaId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Registro de matrícula no encontrado."));
        for (Long docId : documentoIds) {
            if (docId == null) {
                continue;
            }
            DocumentoEstudiante doc = documentoRepository.findByIdAndDireccionId(docId, direccionId).orElse(null);
            if (doc == null) {
                continue;
            }
            if (doc.getMatricula() == null || doc.getMatricula().getId().equals(matricula.getId())) {
                doc.setMatricula(matricula);
                documentoRepository.save(doc);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void vincularAEstudiante(Long direccionId, Long estudianteId, List<Long> documentoIds) {
        if (documentoIds == null || documentoIds.isEmpty()) {
            return;
        }
        Usuario estudiante = obtenerEstudianteDeDireccion(direccionId, estudianteId);
        for (Long docId : documentoIds) {
            if (docId == null) {
                continue;
            }
            DocumentoEstudiante doc = documentoRepository.findByIdAndDireccionId(docId, direccionId).orElse(null);
            if (doc == null) {
                continue;
            }
            if (doc.getEstudiante() == null || doc.getEstudiante().getId().equals(estudiante.getId())) {
                doc.setEstudiante(estudiante);
                documentoRepository.save(doc);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void transferirDeMatriculaAEstudiante(Long direccionId, Long matriculaId, Usuario estudiante) {
        if (matriculaId == null || estudiante == null) {
            return;
        }
        List<DocumentoEstudiante> docs = documentoRepository
                .findByMatriculaIdAndDireccionIdOrderByFechaCreacionDesc(matriculaId, direccionId);
        for (DocumentoEstudiante doc : docs) {
            doc.setEstudiante(estudiante);
            documentoRepository.save(doc);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public DocumentoEstudiante modificar(Long direccionId, Long documentoId,
            String nuevoNombre, MultipartFile nuevoArchivo) {
        DocumentoEstudiante doc = obtenerDocumento(direccionId, documentoId);
        String nombreLimpio = validarNombre(nuevoNombre);
        doc.setNombre(nombreLimpio);

        String rutaAnterior = null;
        if (nuevoArchivo != null && !nuevoArchivo.isEmpty()) {
            Direccion direccion = obtenerDireccion(direccionId);
            String subcarpeta = resolverSubcarpeta(doc);
            rutaAnterior = doc.getRuta();
            try {
                String nuevaRuta = almacenamientoService.guardar(nuevoArchivo, direccion, MODULO_CARPETA, subcarpeta);
                aplicarMetadatosArchivo(doc, nuevoArchivo, nuevaRuta);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo guardar el archivo seleccionado. Intenta de nuevo.");
            }
        }

        DocumentoEstudiante guardado = documentoRepository.save(doc);
        if (rutaAnterior != null) {
            almacenamientoService.eliminar(rutaAnterior);
        }
        log.info("Documento actualizado: id={}, nombre={}", guardado.getId(), guardado.getNombre());
        return guardado;
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminar(Long direccionId, Long documentoId) {
        DocumentoEstudiante doc = obtenerDocumento(direccionId, documentoId);
        String ruta = doc.getRuta();
        documentoRepository.delete(doc);
        almacenamientoService.eliminar(ruta);
        log.info("Documento eliminado: id={}, nombre={}", documentoId, doc.getNombre());
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminarDeMatricula(Long direccionId, Long matriculaId) {
        List<DocumentoEstudiante> docs = documentoRepository
                .findByMatriculaIdAndDireccionIdOrderByFechaCreacionDesc(matriculaId, direccionId);
        for (DocumentoEstudiante doc : docs) {
            if (doc.getEstudiante() != null) {
                doc.setMatricula(null);
                documentoRepository.save(doc);
            } else {
                String ruta = doc.getRuta();
                documentoRepository.delete(doc);
                almacenamientoService.eliminar(ruta);
            }
        }
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ArchivoDescarga prepararDescarga(Long direccionId, Long documentoId) {
        DocumentoEstudiante doc = obtenerDocumento(direccionId, documentoId);
        Path rutaFisica = almacenamientoService.resolver(doc.getRuta());
        if (!Files.exists(rutaFisica) || !Files.isRegularFile(rutaFisica)) {
            throw new IllegalArgumentException("El archivo solicitado ya no está disponible en el servidor.");
        }
        String contentType = doc.getContentType();
        if (contentType == null || contentType.isBlank()) {
            try {
                contentType = Files.probeContentType(rutaFisica);
            } catch (IOException ignored) {
                contentType = null;
            }
        }
        if (contentType == null || contentType.isBlank()) {
            contentType = "application/octet-stream";
        }
        return new ArchivoDescarga(doc, rutaFisica, contentType);
    }

    // ─── Internos ──────────────────────────────────────────────────────────────

    private DocumentoEstudiante guardarNuevo(Direccion direccion, MatriculaEstudiante matricula,
            Usuario estudiante, String nombre, MultipartFile archivo, String subcarpeta) {
        String nombreLimpio = validarNombre(nombre);
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("Debes seleccionar un archivo para subir.");
        }
        String ruta;
        try {
            ruta = almacenamientoService.guardar(archivo, direccion, MODULO_CARPETA, subcarpeta);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo guardar el archivo. Intenta de nuevo.");
        }

        DocumentoEstudiante doc = new DocumentoEstudiante();
        doc.setDireccion(direccion);
        doc.setMatricula(matricula);
        doc.setEstudiante(estudiante);
        doc.setNombre(nombreLimpio);
        aplicarMetadatosArchivo(doc, archivo, ruta);

        DocumentoEstudiante guardado = documentoRepository.save(doc);
        log.info("Documento subido: id={}, nombre={}, archivo={}",
                guardado.getId(), guardado.getNombre(), guardado.getNombreArchivo());
        return guardado;
    }

    private void aplicarMetadatosArchivo(DocumentoEstudiante doc, MultipartFile archivo, String ruta) {
        String original = limpiarNombreArchivo(archivo.getOriginalFilename());
        doc.setNombreArchivo(original);
        doc.setRuta(ruta);
        doc.setExtension(extraerExtension(original));
        String ct = archivo.getContentType();
        doc.setContentType(ct != null && ct.length() > 120 ? ct.substring(0, 120) : ct);
        doc.setTamanoBytes(archivo.getSize());
    }

    private String resolverSubcarpeta(DocumentoEstudiante doc) {
        if (doc.getEstudiante() != null) {
            return "estudiante-" + doc.getEstudiante().getId();
        }
        if (doc.getMatricula() != null) {
            return "matricula-" + doc.getMatricula().getId();
        }
        return "pendientes";
    }

    private Direccion obtenerDireccion(Long direccionId) {
        return direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada."));
    }

    private MatriculaEstudiante obtenerMatriculaAbierta(Long direccionId, Long matriculaId) {
        MatriculaEstudiante m = matriculaRepository.findByIdAndDireccionId(matriculaId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Registro de matrícula no encontrado."));
        if (m.getEstado() == EstadoMatricula.COMPLETADA) {
            throw new IllegalArgumentException("Esta matrícula ya fue completada y se encuentra en Expedientes.");
        }
        return m;
    }

    private Usuario obtenerEstudianteDeDireccion(Long direccionId, Long estudianteId) {
        Usuario u = usuarioRepository.findById(estudianteId)
                .orElseThrow(() -> new IllegalArgumentException("Estudiante no encontrado."));
        boolean pertenece = u.getDirecciones().stream().anyMatch(d -> d.getId().equals(direccionId));
        if (!pertenece) {
            throw new IllegalArgumentException("Estudiante no encontrado en esta dirección.");
        }
        return u;
    }

    private DocumentoEstudiante obtenerDocumento(Long direccionId, Long documentoId) {
        return documentoRepository.findByIdAndDireccionId(documentoId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Documento no encontrado."));
    }

    private static String validarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("Debes indicar el nombre del documento antes de subirlo.");
        }
        String limpio = nombre.trim();
        if (limpio.length() > 150) {
            throw new IllegalArgumentException("El nombre del documento no puede superar los 150 caracteres.");
        }
        return limpio;
    }

    private static String limpiarNombreArchivo(String original) {
        if (original == null || original.isBlank()) {
            return "archivo";
        }
        String soloNombre = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1).trim();
        if (soloNombre.isEmpty()) {
            return "archivo";
        }
        return soloNombre.length() > 255 ? soloNombre.substring(0, 255) : soloNombre;
    }

    private static String extraerExtension(String nombreArchivo) {
        int punto = nombreArchivo.lastIndexOf('.');
        if (punto <= 0 || punto == nombreArchivo.length() - 1) {
            return null;
        }
        String ext = nombreArchivo.substring(punto + 1).trim().toLowerCase(Locale.ROOT);
        return ext.length() > 20 ? ext.substring(0, 20) : ext;
    }
}
