package com.chavescr.nexa.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.TipoNodo;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.NubeNodoAccesoRepository;
import com.chavescr.nexa.repository.NubeNodoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class NubeNodoService {

    private static final Logger log = LoggerFactory.getLogger(NubeNodoService.class);
    private static final Set<String> FORMATOS_OFFICE = Set.of(
            "DOCX", "DOC", "XLSX", "XLS", "PPTX", "PPT", "ODT", "ODS", "ODP");

    @Value("${ruta.recursos}")
    private String rutaRecursos;

    private final NubeNodoRepository repository;
    private final DireccionRepository direccionRepository;
    private final DocumentConversionService conversionService;
    private final UsuarioRepository usuarioRepository;
    private final NubeNodoAccesoRepository accesoRepository;
    private final InstitucionService institucionService;
    private final AlmacenamientoService almacenamientoService;
    private final NubeAccesoService accesoService;

    public NubeNodoService(NubeNodoRepository repository,
            DireccionRepository direccionRepository,
            DocumentConversionService conversionService,
            UsuarioRepository usuarioRepository,
            NubeNodoAccesoRepository accesoRepository,
            InstitucionService institucionService,
            AlmacenamientoService almacenamientoService,
            NubeAccesoService accesoService) {
        this.repository = repository;
        this.direccionRepository = direccionRepository;
        this.conversionService = conversionService;
        this.usuarioRepository = usuarioRepository;
        this.accesoRepository = accesoRepository;
        this.institucionService = institucionService;
        this.almacenamientoService = almacenamientoService;
        this.accesoService = accesoService;
    }

    public String getRutaRecursos() {
        return rutaRecursos;
    }

    public List<NubeNodo> obtenerNodosRaiz() {
        return repository.findByPadreIsNullAndFechaEliminacionIsNullOrderByTipoAscNombreAsc();
    }

    public List<NubeNodo> obtenerNodosPorPadre(Long padreId) {
        return repository.findByPadreIdAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(padreId);
    }

    /**
     * Nodos que la pantalla de Nube ya le muestra a esta persona. {@code padreId} nulo es la raíz.
     * Solo administrador ve todo; el resto pasa por el mismo acceso que la lista.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> listarVisibles(Long usuarioId, boolean esAdmin, Long padreId) {
        Usuario usuario = usuarioRepository.findById(usuarioId).orElse(null);
        if (usuario == null) {
            return List.of();
        }
        if (padreId != null) {
            NubeNodo padre = repository.findById(padreId).orElse(null);
            if (padre == null || !accesoService.puedeVer(padre, usuario, esAdmin)) {
                return List.of();
            }
        }
        List<NubeNodo> nodos = padreId == null ? obtenerNodosRaiz() : obtenerNodosPorPadre(padreId);
        return nodos.stream().filter(nodo -> accesoService.puedeVer(nodo, usuario, esAdmin)).toList();
    }

    public List<NubeNodo> obtenerPapelera() {
        return repository.findRaicesEnPapelera();
    }

    public List<NubeNodo> obtenerRecientes() {
        return repository.findTop50ByFechaEliminacionIsNullAndUltimoAccesoIsNotNullOrderByUltimoAccesoDesc();
    }

    @Transactional(rollbackFor = Exception.class)
    public void moverNodo(Long id, Long destinoId) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));

        if (destinoId != null) {
            if (destinoId.equals(id) || esDescendienteOMismo(destinoId, id)) {
                throw new IllegalArgumentException(
                        "No se puede mover una carpeta dentro de sí misma o de una subcarpeta suya");
            }
            NubeNodo destino = repository.findById(destinoId)
                    .orElseThrow(() -> new IllegalArgumentException("Carpeta de destino no encontrada"));
            nodo.setPadre(destino);
        } else {
            nodo.setPadre(null);
        }

        repository.save(nodo);
    }

    // ¿"candidatoId" es el mismo nodo que "origenId", o desciende de él? (camina hacia arriba por padre)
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

    // Carpetas navegables en el selector de "Mover a...": excluye la que se mueve, sus propias
    // subcarpetas (evita referencias circulares) y lo que esté en la papelera.
    public List<NubeNodo> obtenerCarpetasParaMover(Long padreId, Long idExcluir) {
        List<NubeNodo> nivel = padreId != null ? obtenerNodosPorPadre(padreId) : obtenerNodosRaiz();
        return nivel.stream()
                .filter(n -> n.getTipo() == TipoNodo.CARPETA)
                .filter(n -> !n.getId().equals(idExcluir) && !esDescendienteOMismo(n.getId(), idExcluir))
                .collect(Collectors.toList());
    }

    public Optional<NubeNodo> obtenerNodo(Long id) {
        return repository.findById(id);
    }

    @Transactional
    public NubeNodo crearCarpeta(String nombre, Long padreId, Long propietarioId, Long direccionId) {
        NubeNodo carpeta = new NubeNodo();
        carpeta.setNombre(nombre);
        carpeta.setTipo(TipoNodo.CARPETA);

        if (padreId != null) {
            NubeNodo padre = repository.findById(padreId)
                    .orElseThrow(() -> new IllegalArgumentException("Carpeta padre no encontrada"));
            carpeta.setPadre(padre);
        }

        if (propietarioId != null) {
            usuarioRepository.findById(propietarioId).ifPresent(carpeta::setPropietario);
        }

        if (direccionId != null) {
            direccionRepository.findById(direccionId).ifPresent(carpeta::setDireccion);
        }

        return repository.save(carpeta);
    }

    @Transactional
    public void registrarAcceso(Long id) {
        repository.findById(id).ifPresent(nodo -> {
            nodo.setUltimoAcceso(LocalDateTime.now());
            repository.save(nodo);
        });
    }

    public List<NubeNodo> obtenerRutaBreadcrumb(Long nodoId) {
        List<NubeNodo> ruta = new ArrayList<>();
        if (nodoId == null) {
            return ruta;
        }

        NubeNodo actual = repository.findById(nodoId).orElse(null);
        while (actual != null) {
            ruta.add(actual);
            actual = actual.getPadre();
        }

        Collections.reverse(ruta);
        return ruta;
    }

    @Transactional(rollbackFor = Exception.class)
    public NubeNodo subirArchivo(MultipartFile archivo, Long padreId, Long direccionId, Long propietarioId)
            throws IOException {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("El archivo está vacío o es nulo");
        }

        Direccion direccion = direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
        String carpetaInstitucion = almacenamientoService.carpetaInstitucion(direccion);

        Path directorioDestino = Paths.get(rutaRecursos, carpetaInstitucion, "nube-nexa");
        if (!Files.exists(directorioDestino)) {
            Files.createDirectories(directorioDestino);
        }

        String nombreOriginal = archivo.getOriginalFilename();
        String extension = "";
        if (nombreOriginal != null && nombreOriginal.contains(".")) {
            extension = nombreOriginal.substring(nombreOriginal.lastIndexOf(".") + 1).toUpperCase();
        }

        String nombreArchivoUnico = UUID.randomUUID().toString() + "_" + nombreOriginal;
        Path rutaDestino = directorioDestino.resolve(nombreArchivoUnico);

        Files.copy(archivo.getInputStream(), rutaDestino, StandardCopyOption.REPLACE_EXISTING);

        String rutaRelativa = carpetaInstitucion + "/nube-nexa/" + nombreArchivoUnico;

        NubeNodo nodoArchivo = new NubeNodo();
        nodoArchivo.setNombre(nombreOriginal);
        nodoArchivo.setTipo(TipoNodo.ARCHIVO);
        nodoArchivo.setExtension(extension);
        nodoArchivo.setTamanoBytes(archivo.getSize());
        nodoArchivo.setUrlArchivo(rutaRelativa);
        nodoArchivo.setDireccion(direccion);

        if (padreId != null) {
            NubeNodo padre = repository.findById(padreId)
                    .orElseThrow(() -> new IllegalArgumentException("Carpeta padre no encontrada"));
            nodoArchivo.setPadre(padre);
        }

        if (propietarioId != null) {
            usuarioRepository.findById(propietarioId).ifPresent(nodoArchivo::setPropietario);
        }

        return repository.save(nodoArchivo);
    }

    // Reubica los archivos guardados con el esquema anterior (<código-presupuestario>/nube-nexa/...)
    // en la carpeta de su institución (<cédula>/nube-nexa/...) y actualiza sus rutas. Idempotente:
    // los que ya están en su carpeta se saltan, y los de instituciones sin cédula quedan intactos
    // hasta que se les registre una.
    @Transactional(rollbackFor = Exception.class)
    public void migrarArchivosACarpetaInstitucion() {
        institucionService.asegurarInstituciones();

        Set<Long> direccionesSinCedula = new HashSet<>();
        Set<Path> carpetasAnteriores = new HashSet<>();
        int movidos = 0;

        for (NubeNodo nodo : repository.findByTipoAndUrlArchivoIsNotNull(TipoNodo.ARCHIVO)) {
            Direccion direccion = nodo.getDireccion();
            if (direccion == null) {
                continue;
            }
            String carpeta = almacenamientoService.carpetaInstitucionOpcional(direccion);
            if (carpeta == null) {
                if (direccionesSinCedula.add(direccion.getId())) {
                    log.warn("Nube Nexa: la institución de la dirección '{}' (id {}) no tiene cédula; "
                            + "sus archivos no se reubican hasta que se registre una.",
                            direccion.getNombre(), direccion.getId());
                }
                continue;
            }

            String prefijo = carpeta + "/nube-nexa/";
            if (nodo.getUrlArchivo().startsWith(prefijo)) {
                continue;
            }

            String nuevaUrl;
            try {
                nuevaUrl = reubicar(nodo.getUrlArchivo(), prefijo);
            } catch (IOException e) {
                log.error("Nube Nexa: no se pudo reubicar el archivo del nodo {} ({})", nodo.getId(),
                        nodo.getUrlArchivo(), e);
                continue;
            }
            if (nuevaUrl == null) {
                log.warn("Nube Nexa: archivo físico no encontrado para el nodo {} ({}); se deja sin reubicar.",
                        nodo.getId(), nodo.getUrlArchivo());
                continue;
            }
            carpetasAnteriores.add(Paths.get(rutaRecursos).resolve(nodo.getUrlArchivo()).getParent());
            nodo.setUrlArchivo(nuevaUrl);

            // Si la vista previa no se puede mover se descarta; generarPreview la regenera a demanda.
            if (nodo.getUrlPrevisualizacion() != null) {
                String nuevaPreview = null;
                try {
                    nuevaPreview = reubicar(nodo.getUrlPrevisualizacion(), prefijo);
                } catch (IOException e) {
                    log.warn("Nube Nexa: no se pudo reubicar la vista previa del nodo {}", nodo.getId(), e);
                }
                nodo.setUrlPrevisualizacion(nuevaPreview);
            }

            repository.save(nodo);
            movidos++;
        }

        eliminarCarpetasVacias(carpetasAnteriores);
        if (movidos > 0) {
            log.info("Nube Nexa: {} archivo(s) reubicado(s) en la carpeta de su institución.", movidos);
        }
    }

    // Mueve el archivo físico a <prefijo><nombre> y devuelve la nueva ruta relativa, o null si no existe.
    private String reubicar(String urlActual, String prefijo) throws IOException {
        String nuevaUrl = prefijo + Paths.get(urlActual).getFileName().toString();
        Path origen = Paths.get(rutaRecursos).resolve(urlActual);
        Path destino = Paths.get(rutaRecursos).resolve(nuevaUrl);

        if (Files.exists(origen)) {
            Files.createDirectories(destino.getParent());
            Files.move(origen, destino, StandardCopyOption.REPLACE_EXISTING);
            return nuevaUrl;
        }
        // Ya se movió en una corrida anterior cuya transacción no llegó a confirmar la nueva ruta
        return Files.exists(destino) ? nuevaUrl : null;
    }

    // Limpia <código>/nube-nexa y <código> si quedaron vacías tras la migración.
    private void eliminarCarpetasVacias(Set<Path> carpetas) {
        Path raiz = Paths.get(rutaRecursos);
        for (Path carpeta : carpetas) {
            Path actual = carpeta;
            while (actual != null && !actual.equals(raiz) && actual.startsWith(raiz)) {
                try {
                    Files.deleteIfExists(actual);
                } catch (IOException e) {
                    break; // no vacía (DirectoryNotEmptyException) o sin permisos: se deja
                }
                actual = actual.getParent();
            }
        }
    }

    public boolean generarPreview(Long nodoId) {
        NubeNodo nodo = repository.findById(nodoId).orElse(null);
        if (nodo == null || nodo.getTipo() != TipoNodo.ARCHIVO) {
            return false;
        }

        if (nodo.getUrlPrevisualizacion() != null) {
            Path previewPath = Paths.get(rutaRecursos).resolve(nodo.getUrlPrevisualizacion());
            if (Files.exists(previewPath)) {
                return true;
            }
        }

        String ext = nodo.getExtension();
        if (ext == null || !FORMATOS_OFFICE.contains(ext.toUpperCase())) {
            return false;
        }

        Path archivoOriginal = Paths.get(rutaRecursos).resolve(nodo.getUrlArchivo());
        if (!Files.exists(archivoOriginal)) {
            log.warn("Archivo original no encontrado para preview del nodo {}: {}", nodoId,
                    nodo.getUrlArchivo());
            return false;
        }

        String rutaRelativaPreview = generarRutaPreview(nodo.getUrlArchivo());
        Path rutaSalidaPreview = Paths.get(rutaRecursos).resolve(rutaRelativaPreview);

        Path resultado = conversionService.convertirAPdf(archivoOriginal, rutaSalidaPreview);
        if (resultado != null) {
            nodo.setUrlPrevisualizacion(rutaRelativaPreview);
            repository.save(nodo);
            log.info("Preview generado para nodo {}: {}", nodoId, rutaRelativaPreview);
            return true;
        }

        log.warn("No se pudo generar preview para nodo {} (ext: {}). El usuario podrá descargar el original.",
                nodoId, ext);
        return false;
    }

    private String generarRutaPreview(String urlArchivo) {
        int lastDot = urlArchivo.lastIndexOf('.');
        if (lastDot > 0) {
            return urlArchivo.substring(0, lastDot) + "_preview.pdf";
        }
        return urlArchivo + "_preview.pdf";
    }

    @Transactional(rollbackFor = Exception.class)
    public void actualizarDescripcion(Long id, String descripcion) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));
        nodo.setDescripcion(descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null);
        repository.save(nodo);
    }

    @Transactional(rollbackFor = Exception.class)
    public void renombrarNodo(Long id, String nuevoNombre) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));
        nodo.setNombre(nuevoNombre);
        repository.save(nodo);
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminarNodo(Long id) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));

        marcarEliminado(nodo, LocalDateTime.now());
    }

    @Transactional(rollbackFor = Exception.class)
    public void restaurarNodo(Long id) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));

        marcarEliminado(nodo, null);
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

    @Transactional(rollbackFor = Exception.class)
    public void eliminarNodoDefinitivamente(Long id) {
        NubeNodo nodo = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Nodo no encontrado"));

        eliminarFisicamente(nodo);
        eliminarAccesos(nodo);
        repository.delete(nodo);
    }

    // Los accesos compartidos (nube_nodo_accesos) no tienen ON DELETE CASCADE hacia nube_nodos,
    // así que hay que borrarlos explícitamente antes de purgar el nodo (y sus descendientes)
    // o la eliminación física falla por violación de llave foránea.
    private void eliminarAccesos(NubeNodo nodo) {
        accesoRepository.deleteByNodoId(nodo.getId());
        if (nodo.getTipo() == TipoNodo.CARPETA) {
            for (NubeNodo hijo : nodo.getHijos()) {
                eliminarAccesos(hijo);
            }
        }
    }

    private void eliminarFisicamente(NubeNodo nodo) {
        if (nodo.getTipo() == TipoNodo.ARCHIVO && nodo.getUrlArchivo() != null) {
            try {
                Path rutaFisica = Paths.get(rutaRecursos).resolve(nodo.getUrlArchivo());
                Files.deleteIfExists(rutaFisica);
            } catch (IOException e) {
                e.printStackTrace();
            }
            if (nodo.getUrlPrevisualizacion() != null) {
                try {
                    Path rutaPreview = Paths.get(rutaRecursos).resolve(nodo.getUrlPrevisualizacion());
                    Files.deleteIfExists(rutaPreview);
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        } else if (nodo.getTipo() == TipoNodo.CARPETA) {
            for (NubeNodo hijo : nodo.getHijos()) {
                eliminarFisicamente(hijo);
            }
        }
    }
}
