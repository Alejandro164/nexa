package com.chavescr.nexa.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.CupoNube;
import com.chavescr.nexa.dto.EnlaceDescargaNube;
import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.dto.UrlSubidaNube;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.NubeNodoAcceso;
import com.chavescr.nexa.entity.TipoNodo;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.NubeNodoAccesoRepository;
import com.chavescr.nexa.repository.NubeNodoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class NubeNodoService {

    private static final Logger log = LoggerFactory.getLogger(NubeNodoService.class);
    private static final Set<String> FORMATOS_OFFICE = Set.of(
            "DOCX", "DOC", "XLSX", "XLS", "PPTX", "PPT", "ODT", "ODS", "ODP");
    private static final long TOPE_PUT_BYTES = 5L * 1024 * 1024 * 1024;
    public static final int DESCRIPCION_MAX = 800;
    private static final String TIPO_BINARIO = "application/octet-stream";
    private static final Duration VIGENCIA_ENVIO = Duration.ofHours(24);
    private static final int TOPE_BUSQUEDA = 100;

    private final NubeNodoRepository repository;
    private final NubeNodoAccesoRepository accesos;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final DocumentConversionService conversionService;
    private final AlmacenObjetos almacen;
    private final NubePermisoService permisoService;
    private final NubeAccesoService accesoService;
    private final TransactionTemplate escritura;
    private final long maxBytes;
    private final String rutaRecursos;

    public NubeNodoService(NubeNodoRepository repository, NubeNodoAccesoRepository accesos,
            DireccionRepository direccionRepository, UsuarioRepository usuarioRepository,
            DocumentConversionService conversionService, AlmacenObjetos almacen,
            NubePermisoService permisoService, NubeAccesoService accesoService,
            PlatformTransactionManager transacciones,
            @Value("${nube.max-tamano-mb:100}") int maxTamanoMb,
            @Value("${ruta.recursos:/home/datos-nexa}") String rutaRecursos) {
        this.repository = repository;
        this.accesos = accesos;
        this.direccionRepository = direccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.conversionService = conversionService;
        this.almacen = almacen;
        this.permisoService = permisoService;
        this.accesoService = accesoService;
        this.escritura = new TransactionTemplate(transacciones);
        long configurado = maxTamanoMb * 1024L * 1024L;
        if (configurado <= 0) {
            configurado = 100L * 1024 * 1024;
        }
        this.maxBytes = Math.min(configurado, TOPE_PUT_BYTES);
        this.rutaRecursos = rutaRecursos;
    }

    public String getRutaRecursos() {
        return rutaRecursos;
    }

    public boolean almacenConfigurado() {
        return almacen.configurado();
    }

    /** Mantenido como no-op tras migrar el almacenamiento de Nube Nexa a Cloudflare R2. */
    public void migrarArchivosACarpetaInstitucion() {
        // Nube Nexa utiliza Cloudflare R2 con prefijo aislado por institución/dirección.
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerNodosRaiz(Long direccionId) {
        return repository.findByDireccionIdAndPadreIsNullAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerNodosRaizDePropietario(Long direccionId, Long propietarioId) {
        if (direccionId == null || propietarioId == null) {
            return List.of();
        }
        return repository.findByDireccionIdAndPadreIsNullAndPropietarioIdAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(
                direccionId, propietarioId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean tieneNodosRaizDePropietario(Long direccionId, Long propietarioId) {
        if (direccionId == null || propietarioId == null) {
            return false;
        }
        return repository.existsByDireccionIdAndPadreIsNullAndPropietarioIdAndFechaEliminacionIsNull(
                direccionId, propietarioId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerNodosPorPadre(Long direccionId, Long padreId) {
        return repository.findByDireccionIdAndPadreIdAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(direccionId,
                padreId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerPapelera(Long direccionId) {
        return repository.findRaicesEnPapelera(direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerRecientes(Long direccionId) {
        return repository
                .findTop50ByDireccionIdAndFechaEliminacionIsNullAndUltimoAccesoIsNotNullOrderByUltimoAccesoDesc(
                        direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> buscar(Long direccionId, String q) {
        String texto = q == null ? "" : q.trim();
        if (texto.isEmpty()) {
            return List.of();
        }
        if (texto.length() > 80) {
            texto = texto.substring(0, 80);
        }
        return repository.buscarPorNombre(direccionId, escaparLike(texto), PageRequest.of(0, TOPE_BUSQUEDA));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Optional<NubeNodo> obtenerNodo(Long id) {
        return repository.findById(id);
    }

    /**
     * Nodos visibles para una persona en su dirección activa según la matriz de permisos por rol.
     * Usado por herramientas de lectura como el asistente IA.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> listarVisibles(Long direccionId, Long usuarioId, Collection<String> roles, Long padreId) {
        if (direccionId == null || usuarioId == null) {
            return List.of();
        }
        PermisosEfectivosNube permisos = permisoService.efectivos(direccionId, roles);
        if (!permisos.ver()) {
            return List.of();
        }
        if (permisos.verTodos()) {
            if (padreId == null) {
                return obtenerNodosRaiz(direccionId);
            }
            NubeNodo padre = repository.findById(padreId).orElse(null);
            if (padre == null || padre.getDireccion() == null
                    || !direccionId.equals(padre.getDireccion().getId())
                    || padre.getFechaEliminacion() != null) {
                return List.of();
            }
            return obtenerNodosPorPadre(direccionId, padreId);
        }
        if (padreId == null) {
            Map<Long, NubeNodo> combinados = new LinkedHashMap<>();
            for (NubeNodo propio : obtenerNodosRaizDePropietario(direccionId, usuarioId)) {
                combinados.put(propio.getId(), propio);
            }
            for (NubeNodoAcceso acceso : accesoService.listarRecibidos(direccionId, usuarioId)) {
                NubeNodo nodo = acceso.getNodo();
                if (nodo != null) {
                    combinados.putIfAbsent(nodo.getId(), nodo);
                }
            }
            return List.copyOf(combinados.values());
        }
        if (!accesoService.tieneAccesoActivo(padreId, usuarioId, direccionId)) {
            return List.of();
        }
        return obtenerNodosPorPadre(direccionId, padreId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void moverNodo(Long id, Long destinoId, Long direccionId) {
        NubeNodo nodo = nodoDeDireccion(id, direccionId);
        if (destinoId != null) {
            if (destinoId.equals(id) || esDescendienteOMismo(destinoId, id)) {
                throw new IllegalArgumentException(
                        "No se puede mover una carpeta dentro de sí misma o de una subcarpeta suya");
            }
            NubeNodo destino = nodoDeDireccion(destinoId, direccionId);
            if (destino.getTipo() != TipoNodo.CARPETA) {
                throw new IllegalArgumentException("El destino no es una carpeta");
            }
            nodo.setPadre(destino);
        } else {
            nodo.setPadre(null);
        }
        repository.save(nodo);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerCarpetasParaMover(Long direccionId, Long padreId, Long idExcluir) {
        List<NubeNodo> nivel = padreId != null ? obtenerNodosPorPadre(direccionId, padreId)
                : obtenerNodosRaiz(direccionId);
        return filtrarCarpetasParaMover(nivel, idExcluir);
    }

    /**
     * Carpetas destino en el primer nivel del selector de mover para usuarios sin {@code verTodos}:
     * incluye sus carpetas raíz propias y las carpetas compartidas con ellos.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerCarpetasDestinoIniciales(Long direccionId, Long usuarioId, Long idExcluir) {
        Map<Long, NubeNodo> candidatas = new LinkedHashMap<>();
        for (NubeNodo propia : obtenerNodosRaizDePropietario(direccionId, usuarioId)) {
            candidatas.put(propia.getId(), propia);
        }
        for (NubeNodoAcceso acceso : accesoService.listarRecibidos(direccionId, usuarioId)) {
            NubeNodo nodo = acceso.getNodo();
            if (nodo != null) {
                candidatas.putIfAbsent(nodo.getId(), nodo);
            }
        }
        return filtrarCarpetasParaMover(candidatas.values(), idExcluir);
    }

    private List<NubeNodo> filtrarCarpetasParaMover(Collection<NubeNodo> candidatas, Long idExcluir) {
        return candidatas.stream()
                .filter(n -> n.getTipo() == TipoNodo.CARPETA && n.getFechaEliminacion() == null)
                .filter(n -> !n.getId().equals(idExcluir) && !esDescendienteOMismo(n.getId(), idExcluir))
                .collect(Collectors.toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public NubeNodo crearCarpeta(String nombre, Long padreId, Long propietarioId, Long direccionId) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre de la carpeta es obligatorio");
        }
        validarNombre(nombre);
        NubeNodo carpeta = new NubeNodo();
        carpeta.setNombre(nombre.trim());
        carpeta.setTipo(TipoNodo.CARPETA);
        carpeta.setDireccion(direccion(direccionId));
        if (padreId != null) {
            carpeta.setPadre(nodoDeDireccion(padreId, direccionId));
        }
        if (propietarioId != null) {
            usuarioRepository.findById(propietarioId).ifPresent(carpeta::setPropietario);
        }
        return repository.save(carpeta);
    }

    @Transactional(rollbackFor = Exception.class)
    public void registrarAcceso(Long id) {
        repository.findById(id).ifPresent(nodo -> {
            nodo.setUltimoAcceso(LocalDateTime.now());
            repository.save(nodo);
        });
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> obtenerRutaBreadcrumb(Long nodoId) {
        List<NubeNodo> ruta = new ArrayList<>();
        NubeNodo actual = nodoId == null ? null : repository.findById(nodoId).orElse(null);
        while (actual != null) {
            ruta.add(actual);
            actual = actual.getPadre();
        }
        Collections.reverse(ruta);
        return ruta;
    }

    /**
     * Arma la clave y firma el {@code PUT} directo a Cloudflare R2. No inserta el nodo:
     * eso ocurre en {@link #confirmarSubida} cuando el objeto ya está en el almacén.
     */
    public UrlSubidaNube prepararSubida(String nombre, String contentType, long tamano, Long padreId,
            Long direccionId) {
        validarNombre(nombre);
        if (tamano <= 0) {
            throw new IllegalArgumentException("El archivo está vacío");
        }
        if (tamano > maxBytes) {
            throw new IllegalArgumentException("El archivo supera el tamaño máximo permitido.");
        }
        exigirCupo(direccionId, tamano);
        if (padreId != null) {
            nodoDeDireccion(padreId, direccionId);
        }
        String tipo = contentType == null || contentType.isBlank() ? TIPO_BINARIO : contentType.trim();
        if (tipo.contains("\r") || tipo.contains("\n")) {
            throw new IllegalArgumentException("El tipo del archivo no es válido.");
        }
        String prefijo = prefijoDe(direccionId);
        String clave = prefijo + "/nube/" + UUID.randomUUID() + "_" + nombre;
        String url = almacen.firmarSubida(clave, tipo, prefijo);
        return new UrlSubidaNube(url, clave, tipo);
    }

    /**
     * Crea el archivo solo si {@code head} confirma la clave de esta dirección y el tamaño real.
     * Repetir la misma clave no inserta otra fila. Si el objeto no cumple, se borra y no hay nodo.
     */
    public void confirmarSubida(String clave, String nombre, long tamano, Long padreId, Long direccionId,
            Long propietarioId) {
        validarNombre(nombre);
        String prefijo = prefijoDe(direccionId);
        exigirClaveDeSubida(clave, prefijo, nombre);
        if (repository.existsByDireccionIdAndUrlArchivo(direccionId, clave)) {
            return;
        }
        OptionalLong real = almacen.tamano(clave, prefijo);
        if (real.isEmpty() || real.getAsLong() != tamano || real.getAsLong() <= 0 || real.getAsLong() > maxBytes) {
            rechazarObjeto(clave, prefijo);
            if (real.isPresent() && real.getAsLong() > maxBytes) {
                throw new IllegalArgumentException("El archivo supera el tamaño máximo permitido.");
            }
            throw new IllegalArgumentException("No se pudo subir el archivo.");
        }
        long tamanoReal = real.getAsLong();
        try {
            escritura.executeWithoutResult(status -> {
                if (repository.existsByDireccionIdAndUrlArchivo(direccionId, clave)) {
                    return;
                }
                exigirCupo(direccionId, tamanoReal);
                guardarArchivoSubido(clave, nombre, tamanoReal, padreId, direccionId, propietarioId);
            });
        } catch (IllegalArgumentException e) {
            rechazarObjeto(clave, prefijo);
            throw e;
        }
    }

    /**
     * Subida desde backend (usada por módulos integrados como Oficios).
     * Si R2 está configurado, guarda el objeto en R2; si no está configurado en desarrollo,
     * conserva compatibilidad guardando bajo {@code ruta.recursos}.
     */
    public NubeNodo subirArchivo(MultipartFile archivo, Long padreId, Long direccionId, Long propietarioId)
            throws IOException {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("El archivo está vacío");
        }
        String original = archivo.getOriginalFilename();
        String nombre = (original == null || original.isBlank()) ? "archivo" : Paths.get(original).getFileName().toString();
        validarNombre(nombre);
        long tamano = archivo.getSize();
        if (tamano > maxBytes) {
            throw new IllegalArgumentException("El archivo supera el tamaño máximo permitido.");
        }
        exigirCupo(direccionId, tamano);

        String prefijo = prefijoDe(direccionId);
        String clave = prefijo + "/nube/" + UUID.randomUUID() + "_" + nombre;
        if (almacen.configurado()) {
            Path tempDir = null;
            try {
                tempDir = Files.createTempDirectory("nexa-upload-");
                Path tempFile = tempDir.resolve("archivo");
                archivo.transferTo(tempFile);
                String tipo = archivo.getContentType();
                almacen.subir(clave, tempFile, tipo == null || tipo.isBlank() ? TIPO_BINARIO : tipo, prefijo);
            } finally {
                borrarTemporal(tempDir);
            }
        } else {
            Path destino = Paths.get(rutaRecursos).toAbsolutePath().normalize().resolve(clave).normalize();
            Files.createDirectories(destino.getParent());
            try (InputStream in = archivo.getInputStream()) {
                Files.copy(in, destino, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return escritura.execute(status -> guardarArchivoSubido(clave, nombre, tamano, padreId, direccionId,
                propietarioId));
    }

    private NubeNodo guardarArchivoSubido(String clave, String nombre, long tamanoReal, Long padreId, Long direccionId,
            Long propietarioId) {
        NubeNodo nodo = new NubeNodo();
        nodo.setNombre(nombre);
        nodo.setTipo(TipoNodo.ARCHIVO);
        nodo.setExtension(extensionDe(nombre));
        nodo.setTamanoBytes(tamanoReal);
        nodo.setUrlArchivo(clave);
        nodo.setDireccion(direccion(direccionId));
        if (padreId != null) {
            nodo.setPadre(nodoDeDireccion(padreId, direccionId));
        }
        if (propietarioId != null) {
            usuarioRepository.findById(propietarioId).ifPresent(nodo::setPropietario);
        }
        return repository.save(nodo);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public String urlDescarga(Long id, Long direccionId, boolean adjunto) {
        NubeNodo archivo = archivoDeDireccion(id, direccionId);
        if (archivo.getUrlArchivo() == null) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        String disposicion = adjunto
                ? DisposicionContenido.adjunto(archivo.getNombre())
                : DisposicionContenido.inline(archivo.getNombre());
        return almacen.firmarLectura(archivo.getUrlArchivo(), disposicion, prefijoDe(direccionId));
    }

    /** Enlace de descarga para enviarlo fuera del sistema. Dura 24 horas. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public EnlaceDescargaNube enlaceEnvio(Long id, Long direccionId) {
        NubeNodo archivo = archivoDeDireccion(id, direccionId);
        if (archivo.getFechaEliminacion() != null || archivo.getUrlArchivo() == null) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        String url = almacen.firmarLectura(archivo.getUrlArchivo(),
                DisposicionContenido.adjunto(archivo.getNombre()), prefijoDe(direccionId), VIGENCIA_ENVIO);
        return new EnlaceDescargaNube(url, archivo.getNombre());
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public String urlPrevisualizacion(Long id, Long direccionId) {
        NubeNodo archivo = archivoDeDireccion(id, direccionId);
        if (archivo.getUrlPrevisualizacion() == null) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        return almacen.firmarLectura(archivo.getUrlPrevisualizacion(),
                DisposicionContenido.inline("preview.pdf"), prefijoDe(direccionId));
    }

    /**
     * Lee el contenido binario de un nodo (desde R2 o respaldo local para archivos legados).
     * Usado por módulos que adjuntan archivos de Nube Nexa (ej. emisión de Oficios).
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public byte[] leerBytes(Long id, Long direccionId) throws IOException {
        NubeNodo archivo = archivoDeDireccion(id, direccionId);
        if (archivo.getUrlArchivo() == null) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        String prefijo = prefijoDe(direccionId);
        if (almacen.configurado() && archivo.getUrlArchivo().startsWith(prefijo + "/")) {
            Optional<InputStream> abierto = almacen.abrir(archivo.getUrlArchivo(), prefijo);
            if (abierto.isPresent()) {
                try (InputStream in = abierto.get()) {
                    return in.readAllBytes();
                }
            }
        }
        Path local = resolverRutaLocalSegura(archivo.getUrlArchivo());
        if (local != null && Files.exists(local)) {
            return Files.readAllBytes(local);
        }
        throw new IOException("Archivo no disponible en el almacenamiento.");
    }

    /**
     * Indica si un nodo existe en almacenamiento local legado (anterior a Cloudflare R2).
     */
    public Optional<Path> archivoLocalLegado(String urlArchivo) {
        Path local = resolverRutaLocalSegura(urlArchivo);
        if (local != null && Files.exists(local) && Files.isRegularFile(local)) {
            return Optional.of(local);
        }
        return Optional.empty();
    }

    /**
     * Baja el original a un temporal, lo convierte a PDF y vuelve a subir la vista previa a R2.
     */
    public boolean generarPreview(Long nodoId) {
        NubeNodo nodo = repository.findById(nodoId).orElse(null);
        if (nodo == null || nodo.getTipo() != TipoNodo.ARCHIVO || nodo.getUrlArchivo() == null
                || nodo.getDireccion() == null) {
            return false;
        }
        String ext = nodo.getExtension();
        if (ext == null || !FORMATOS_OFFICE.contains(ext.toUpperCase(Locale.ROOT))) {
            return false;
        }
        if (!almacen.configurado()) {
            return false;
        }
        String prefijo = prefijoDe(nodo.getDireccion().getId());
        String clavePreview = nodo.getUrlPrevisualizacion() != null
                ? nodo.getUrlPrevisualizacion()
                : generarRutaPreview(nodo.getUrlArchivo());
        if (nodo.getUrlPrevisualizacion() != null && almacen.existe(clavePreview, prefijo)) {
            return true;
        }
        Path directorio = null;
        try {
            directorio = Files.createTempDirectory("nube-preview-");
            Path original = directorio.resolve("original." + ext.toLowerCase(Locale.ROOT));
            Path pdf = directorio.resolve("preview.pdf");
            almacen.descargar(nodo.getUrlArchivo(), original, prefijo);
            Path resultado = conversionService.convertirAPdf(original, pdf);
            if (resultado == null) {
                log.warn("No se pudo generar preview para nodo {} (ext: {}).", nodoId, ext);
                return false;
            }
            almacen.subir(clavePreview, resultado, "application/pdf", prefijo);
            escritura.executeWithoutResult(status -> repository.findById(nodoId).ifPresent(actual -> {
                actual.setUrlPrevisualizacion(clavePreview);
                repository.save(actual);
            }));
            log.info("Preview generado para nodo {}: {}", nodoId, clavePreview);
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("No se pudo generar preview para nodo {}.", nodoId);
            return false;
        } finally {
            borrarTemporal(directorio);
        }
    }

    public void agregarAlZip(NubeNodo nodo, String pathActual, ZipOutputStream zos, Long direccionId)
            throws IOException {
        if (nodo.getTipo() == TipoNodo.ARCHIVO) {
            if (nodo.getUrlArchivo() == null) {
                return;
            }
            Optional<InputStream> abierto = Optional.empty();
            String prefijo = prefijoDe(direccionId);
            if (almacen.configurado() && nodo.getUrlArchivo().startsWith(prefijo + "/")) {
                try {
                    abierto = almacen.abrir(nodo.getUrlArchivo(), prefijo);
                } catch (RuntimeException e) {
                    log.warn("No se pudo leer {} de R2 para el ZIP.", nodo.getUrlArchivo());
                }
            }
            if (abierto.isEmpty()) {
                Optional<Path> legado = archivoLocalLegado(nodo.getUrlArchivo());
                if (legado.isPresent()) {
                    abierto = Optional.of(Files.newInputStream(legado.get()));
                }
            }
            if (abierto.isEmpty()) {
                return;
            }
            try (InputStream in = abierto.get()) {
                zos.putNextEntry(new ZipEntry(pathActual));
                try {
                    in.transferTo(zos);
                } finally {
                    zos.closeEntry();
                }
            }
        } else if (nodo.getTipo() == TipoNodo.CARPETA) {
            List<NubeNodo> hijos = obtenerNodosPorPadre(direccionId, nodo.getId());
            if (hijos == null || hijos.isEmpty()) {
                zos.putNextEntry(new ZipEntry(pathActual));
                zos.closeEntry();
            } else {
                for (NubeNodo hijo : hijos) {
                    String hijoPath = pathActual + hijo.getNombre()
                            + (hijo.getTipo() == TipoNodo.CARPETA ? "/" : "");
                    agregarAlZip(hijo, hijoPath, zos, direccionId);
                }
            }
        }
    }

    private static String generarRutaPreview(String urlArchivo) {
        int lastDot = urlArchivo.lastIndexOf('.');
        if (lastDot > 0) {
            return urlArchivo.substring(0, lastDot) + "_preview.pdf";
        }
        return urlArchivo + "_preview.pdf";
    }

    @Transactional(rollbackFor = Exception.class)
    public void actualizarDescripcion(Long id, String descripcion, Long direccionId) {
        String texto = descripcion == null ? "" : descripcion.trim();
        if (texto.length() > DESCRIPCION_MAX) {
            throw new IllegalArgumentException("La descripción admite hasta 800 caracteres.");
        }
        NubeNodo nodo = nodoDeDireccion(id, direccionId);
        nodo.setDescripcion(texto.isEmpty() ? null : texto);
        repository.save(nodo);
    }

    @Transactional(rollbackFor = Exception.class)
    public void renombrarNodo(Long id, String nuevoNombre, Long direccionId) {
        validarNombre(nuevoNombre);
        NubeNodo nodo = nodoDeDireccion(id, direccionId);
        nodo.setNombre(nuevoNombre.trim());
        repository.save(nodo);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public CupoNube cupo(Long direccionId) {
        return new CupoNube(bytesOcupados(direccionId), CupoNube.LIMITE_BYTES);
    }

    public long tamanoMaximoArchivo() {
        return maxBytes;
    }

    private void exigirCupo(Long direccionId, long tamanoNuevo) {
        long usado = bytesOcupados(direccionId);
        long limite = CupoNube.LIMITE_BYTES;
        if (tamanoNuevo > limite || usado > limite - tamanoNuevo) {
            throw new IllegalArgumentException(new CupoNube(usado, limite).mensajeSinEspacio());
        }
    }

    private long bytesOcupados(Long direccionId) {
        Long suma = repository.sumarTamano(direccionId);
        return suma == null ? 0L : suma;
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminarNodo(Long id, Long direccionId) {
        marcarEliminado(nodoDeDireccion(id, direccionId), LocalDateTime.now());
    }

    @Transactional(rollbackFor = Exception.class)
    public void restaurarNodo(Long id, Long direccionId) {
        marcarEliminado(nodoDeDireccion(id, direccionId), null);
    }

    /** Compatibilidad para módulos que eliminan un nodo ya validado por dirección (ej. Oficios). */
    public void eliminarNodoDefinitivamente(Long id) {
        NubeNodo nodo = repository.findById(id).orElse(null);
        if (nodo == null || nodo.getDireccion() == null) {
            return;
        }
        eliminarNodoDefinitivamente(id, nodo.getDireccion().getId());
    }

    /**
     * Borra la fila y sus accesos en transacción; ya cerrada esa transacción borra el objeto y su vista previa en R2.
     */
    public void eliminarNodoDefinitivamente(Long id, Long direccionId) {
        List<String> claves = escritura.execute(status -> {
            NubeNodo nodo = nodoDeDireccion(id, direccionId);
            List<String> encontradas = recolectarClaves(nodo);
            borrarAccesos(nodo);
            repository.delete(nodo);
            return encontradas;
        });
        if (claves == null || claves.isEmpty()) {
            return;
        }
        String prefijo = prefijoDe(direccionId);
        for (String clave : claves) {
            if (almacen.configurado() && clave.startsWith(prefijo + "/")) {
                try {
                    almacen.borrar(clave, prefijo);
                } catch (RuntimeException e) {
                    log.warn("No se pudo borrar el objeto {} en R2.", clave);
                }
            } else {
                archivoLocalLegado(clave).ifPresent(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignorada) {
                    }
                });
            }
        }
    }

    private void borrarAccesos(NubeNodo nodo) {
        accesos.deleteByNodoId(nodo.getId());
        if (nodo.getHijos() == null) {
            return;
        }
        for (NubeNodo hijo : nodo.getHijos()) {
            borrarAccesos(hijo);
        }
    }

    private void marcarEliminado(NubeNodo nodo, LocalDateTime fecha) {
        nodo.setFechaEliminacion(fecha);
        repository.save(nodo);
        if (nodo.getTipo() == TipoNodo.CARPETA) {
            for (NubeNodo hijo : nodo.getHijos()) {
                marcarEliminado(hijo, fecha);
            }
        }
    }

    private List<String> recolectarClaves(NubeNodo nodo) {
        List<String> claves = new ArrayList<>();
        if (nodo.getTipo() == TipoNodo.ARCHIVO) {
            if (nodo.getUrlArchivo() != null) {
                claves.add(nodo.getUrlArchivo());
            }
            if (nodo.getUrlPrevisualizacion() != null) {
                claves.add(nodo.getUrlPrevisualizacion());
            }
        } else if (nodo.getTipo() == TipoNodo.CARPETA && nodo.getHijos() != null) {
            for (NubeNodo hijo : nodo.getHijos()) {
                claves.addAll(recolectarClaves(hijo));
            }
        }
        return claves;
    }

    private void rechazarObjeto(String clave, String prefijo) {
        try {
            almacen.borrar(clave, prefijo);
        } catch (RuntimeException e) {
            log.warn("No se pudo borrar el objeto rechazado {}.", clave);
        }
    }

    private boolean esDescendienteOMismo(Long candidatoId, Long origenId) {
        NubeNodo actual = repository.findById(candidatoId).orElse(null);
        while (actual != null) {
            if (actual.getId().equals(origenId)) {
                return true;
            }
            actual = actual.getPadre();
        }
        return false;
    }

    private NubeNodo nodoDeDireccion(Long id, Long direccionId) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Elemento no encontrado"));
        if (nodo.getDireccion() == null || !nodo.getDireccion().getId().equals(direccionId)) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        return nodo;
    }

    private NubeNodo archivoDeDireccion(Long id, Long direccionId) {
        NubeNodo nodo = nodoDeDireccion(id, direccionId);
        if (nodo.getTipo() != TipoNodo.ARCHIVO) {
            throw new IllegalArgumentException("El nodo no es un archivo");
        }
        return nodo;
    }

    private Direccion direccion(Long direccionId) {
        return direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
    }

    public String prefijoDe(Long direccionId) {
        return carpetaDireccion(direccion(direccionId));
    }

    private static String carpetaDireccion(Direccion direccion) {
        String cedula = direccion.getInstitucion() != null ? direccion.getInstitucion().getCedula() : null;
        String digitos = cedula == null ? "" : cedula.replaceAll("\\D", "");
        if (digitos.isBlank()) {
            return "dir-" + direccion.getId();
        }
        return digitos + "/dir-" + direccion.getId();
    }

    private Path resolverRutaLocalSegura(String urlArchivo) {
        if (urlArchivo == null || urlArchivo.isBlank() || rutaRecursos == null || rutaRecursos.isBlank()) {
            return null;
        }
        try {
            Path raiz = Paths.get(rutaRecursos).toAbsolutePath().normalize();
            Path ruta = raiz.resolve(urlArchivo).normalize();
            return ruta.startsWith(raiz) ? ruta : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String escaparLike(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static void validarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre es obligatorio");
        }
        if (nombre.contains("/") || nombre.contains("\\") || nombre.contains("..")
                || nombre.contains("\r") || nombre.contains("\n")) {
            throw new IllegalArgumentException("El nombre del archivo no es válido.");
        }
    }

    private static void exigirClaveDeSubida(String clave, String prefijo, String nombre) {
        String raiz = prefijo + "/nube/";
        if (clave == null || !clave.startsWith(raiz) || clave.contains("..")) {
            throw new IllegalArgumentException("La clave del archivo no es válida.");
        }
        String resto = clave.substring(raiz.length());
        int separador = resto.indexOf('_');
        if (separador <= 0 || !resto.substring(separador + 1).equals(nombre)) {
            throw new IllegalArgumentException("La clave del archivo no es válida.");
        }
        try {
            UUID.fromString(resto.substring(0, separador));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("La clave del archivo no es válida.");
        }
    }

    private static String extensionDe(String nombre) {
        int punto = nombre.lastIndexOf('.');
        if (punto > 0 && punto < nombre.length() - 1) {
            return nombre.substring(punto + 1).toUpperCase(Locale.ROOT);
        }
        return "";
    }

    private static void borrarTemporal(Path directorio) {
        if (directorio == null) {
            return;
        }
        try {
            Files.walk(directorio)
                    .sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignorada) {
                        }
                    });
        } catch (IOException ignorada) {
        }
    }
}
