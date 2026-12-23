package com.chavescr.nexa.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipFile;

import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import com.chavescr.nexa.entity.ClassroomAdjunto;

import jakarta.annotation.PreDestroy;

/** El PDF de revisión acompaña al original inmutable. Ambos comparten permisos y ciclo de vida. */
@Service
public class ClassroomPdfService {

    private static final Logger log = LoggerFactory.getLogger(ClassroomPdfService.class);
    private final DocumentConversionService conversor;
    private final AlmacenObjetos almacen;
    private final AlmacenamientoService local;
    private final ThreadPoolExecutor cola = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), r -> new Thread(r, "classroom-pdf"));
    private final ConcurrentHashMap<Documento, CompletableFuture<Boolean>> pendientes = new ConcurrentHashMap<>();

    public ClassroomPdfService(DocumentConversionService conversor, AlmacenObjetos almacen, AlmacenamientoService local) {
        this.conversor = conversor;
        this.almacen = almacen;
        this.local = local;
        cola.allowCoreThreadTimeOut(true);
    }

    // Nunca pasar entidades JPA ni datos de sesión al hilo de conversión.
    record Documento(String extension, String prefijo, String clave, Path original, Path pdf) {
        String clavePdf() { return clave + ".revision.pdf"; }
    }

    Documento documento(ClassroomAdjunto adjunto, String prefijo) {
        if (!adjunto.isOfficeRevision()) throw new IllegalArgumentException("Formato de revisión no admitido.");
        if (adjunto.getClaveR2() != null) {
            return new Documento(adjunto.getExtension(), prefijo, adjunto.getClaveR2(), null, null);
        }
        Path original = local.resolver(adjunto.getRuta());
        return new Documento(adjunto.getExtension(), null, null, original,
                original.resolveSibling("revision-" + adjunto.getId() + ".pdf"));
    }

    // Si la cola está llena, la entrega sigue disponible y el visor vuelve a solicitar la conversión.
    CompletableFuture<Boolean> preparar(Documento doc) {
        CompletableFuture<Boolean> resultado = new CompletableFuture<>();
        CompletableFuture<Boolean> enCurso = pendientes.putIfAbsent(doc, resultado);
        if (enCurso != null) return enCurso;
        try {
            cola.execute(() -> {
                try {
                    resultado.complete(convertir(doc));
                } catch (IOException | RuntimeException e) {
                    log.warn("No se pudo preparar la revisión de un archivo {} de Classroom.", doc.extension(), e);
                    resultado.complete(false);
                } finally {
                    pendientes.remove(doc, resultado);
                }
            });
        } catch (RejectedExecutionException e) {
            pendientes.remove(doc, resultado);
            resultado.complete(false);
        }
        return resultado;
    }

    Optional<InputStream> abrir(Documento doc) {
        try {
            Optional<InputStream> existente = leer(doc);
            if (existente.isPresent()) return existente;
            // También cubre entregas anteriores y conversiones interrumpidas por un reinicio.
            if (preparar(doc).get(40, TimeUnit.SECONDS)) return leer(doc);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | ExecutionException | TimeoutException e) {
            log.warn("No se pudo abrir el PDF de revisión de Classroom.", e);
        }
        return Optional.empty();
    }

    private Optional<InputStream> leer(Documento doc) throws IOException {
        if (doc.clave() != null) return almacen.abrir(doc.clavePdf(), doc.prefijo());
        return Files.isRegularFile(doc.pdf()) ? Optional.of(Files.newInputStream(doc.pdf())) : Optional.empty();
    }

    private boolean convertir(Documento doc) throws IOException {
        boolean remoto = doc.clave() != null;
        if (remoto ? almacen.existe(doc.clavePdf(), doc.prefijo()) : Files.isRegularFile(doc.pdf())) return true;
        Path temporal = remoto ? Files.createTempDirectory("classroom-pdf-")
                : Files.createTempDirectory(doc.pdf().getParent(), ".classroom-pdf-");
        try {
            Path original = temporal.resolve("original." + doc.extension().toLowerCase(Locale.ROOT));
            if (remoto) almacen.descargar(doc.clave(), original, doc.prefijo());
            else Files.copy(doc.original(), original);
            if (!formatoValido(original, doc.extension())) return false;
            Path pdf = conversor.convertirAPdf(original, temporal.resolve("revision.pdf"));
            if (pdf == null || Files.size(pdf) == 0) return false;
            if (remoto) almacen.subir(doc.clavePdf(), pdf, "application/pdf", doc.prefijo());
            else Files.move(pdf, doc.pdf(), StandardCopyOption.ATOMIC_MOVE);
            return true;
        } finally {
            FileSystemUtils.deleteRecursively(temporal);
        }
    }

    private boolean formatoValido(Path archivo, String extension) throws IOException {
        // No entregar a LibreOffice un archivo arbitrario renombrado por el usuario.
        if (extension.endsWith("X")) {
            try (ZipFile zip = new ZipFile(archivo.toFile())) {
                String contenido = extension.equals("DOCX") ? "word/document.xml" : "ppt/presentation.xml";
                return zip.getEntry("[Content_Types].xml") != null && zip.getEntry(contenido) != null;
            }
        }
        try (POIFSFileSystem ole = new POIFSFileSystem(archivo.toFile(), true)) {
            return ole.getRoot().hasEntry(extension.equals("DOC") ? "WordDocument" : "PowerPoint Document");
        }
    }

    void eliminar(Documento doc) {
        // Una conversión iniciada antes de quitar el adjunto puede terminar después de la eliminación.
        CompletableFuture<Boolean> enCurso = pendientes.get(doc);
        if (enCurso != null) enCurso.thenRun(() -> borrarPdf(doc));
        else borrarPdf(doc);
    }

    private void borrarPdf(Documento doc) {
        try {
            if (doc.clave() != null) almacen.borrar(doc.clavePdf(), doc.prefijo());
            else Files.deleteIfExists(doc.pdf());
        } catch (IOException | RuntimeException e) {
            log.warn("No se pudo eliminar el PDF de revisión de Classroom.", e);
        }
    }

    @PreDestroy
    void cerrar() {
        cola.shutdownNow();
        pendientes.values().forEach(f -> f.complete(false));
    }
}
