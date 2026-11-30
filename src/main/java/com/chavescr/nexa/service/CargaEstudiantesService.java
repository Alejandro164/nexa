package com.chavescr.nexa.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.CargaEstudiantesVistas.Detalle;
import com.chavescr.nexa.dto.CargaEstudiantesVistas.Fila;
import com.chavescr.nexa.dto.CargaEstudiantesVistas.Historial;
import com.chavescr.nexa.dto.CargaEstudiantesVistas.Linea;
import com.chavescr.nexa.dto.CargaEstudiantesVistas.Resultado;
import com.chavescr.nexa.dto.DatosComplementariosEstudianteDTO;
import com.chavescr.nexa.entity.CargaEstudianteEncargado;
import com.chavescr.nexa.entity.CargaEstudianteMatricula;
import com.chavescr.nexa.entity.CargaEstudiantes;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.EstadoCargaEstudiantes;
import com.chavescr.nexa.entity.EstadoMatricula;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.CargaEstudianteEncargadoRepository;
import com.chavescr.nexa.repository.CargaEstudianteMatriculaRepository;
import com.chavescr.nexa.repository.CargaEstudiantesRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MatriculaEstudianteRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class CargaEstudiantesService {

    private static final Logger log = LoggerFactory.getLogger(CargaEstudiantesService.class);
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final List<EstadoMatricula> ABIERTOS = List.of(
            EstadoMatricula.PREMATRICULA, EstadoMatricula.BORRADOR);
    private static final String ROL_ESTUDIANTE = "ROLE_ESTUDIANTE";
    private static final String ROL_PADRE = "ROLE_PADRE";

    private final CargaEstudiantesRepository cargaRepository;
    private final CargaEstudianteMatriculaRepository matriculaLinkRepository;
    private final CargaEstudianteEncargadoRepository encargadoRepository;
    private final MatriculaEstudianteRepository matriculaRepository;
    private final MatriculaEstudianteService matriculaEstudianteService;
    private final PersonalService personalService;
    private final EstudiantePeriodoService estudiantePeriodoService;
    private final NivelAcademicoRepository nivelRepository;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final AlmacenamientoService almacenamientoService;
    private final TransactionTemplate tx;

    private volatile UbicacionesCostaRica ubicaciones;
    private volatile boolean ubicacionesFallo;

    public CargaEstudiantesService(
            CargaEstudiantesRepository cargaRepository,
            CargaEstudianteMatriculaRepository matriculaLinkRepository,
            CargaEstudianteEncargadoRepository encargadoRepository,
            MatriculaEstudianteRepository matriculaRepository,
            MatriculaEstudianteService matriculaEstudianteService,
            PersonalService personalService,
            EstudiantePeriodoService estudiantePeriodoService,
            NivelAcademicoRepository nivelRepository,
            DireccionRepository direccionRepository,
            UsuarioRepository usuarioRepository,
            AlmacenamientoService almacenamientoService,
            PlatformTransactionManager transactionManager) {
        this.cargaRepository = cargaRepository;
        this.matriculaLinkRepository = matriculaLinkRepository;
        this.encargadoRepository = encargadoRepository;
        this.matriculaRepository = matriculaRepository;
        this.matriculaEstudianteService = matriculaEstudianteService;
        this.personalService = personalService;
        this.estudiantePeriodoService = estudiantePeriodoService;
        this.nivelRepository = nivelRepository;
        this.direccionRepository = direccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.almacenamientoService = almacenamientoService;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public byte[] plantilla() throws IOException {
        return CargaEstudiantesExcel.plantilla();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public byte[] ejemplo(Long direccionId) throws IOException {
        Integer activo = estudiantePeriodoService.anioActivo(direccionId);
        List<Integer> anios = estudiantePeriodoService.listarAniosConfigurados(direccionId);
        int periodo = activo != null ? activo
                : (anios.isEmpty() ? java.time.Year.now().getValue() : anios.get(0));
        List<NivelAcademico> activos = nivelRepository.findByDireccionIdOrderByGradoAscSeccionAsc(direccionId)
                .stream()
                .filter(n -> Boolean.TRUE.equals(n.getActivo()))
                .toList();
        NivelAcademico primero = activos.isEmpty() ? null : activos.get(0);
        NivelAcademico segundo = activos.size() > 1 ? activos.get(1) : primero;
        return CargaEstudiantesExcel.ejemplo(
                periodo,
                primero != null ? primero.getGrado() : 7,
                primero != null ? primero.getSeccion() : "",
                segundo != null ? segundo.getGrado() : 8,
                segundo != null ? segundo.getSeccion() : "");
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Historial listar(Long direccionId, int pagina, int tamano) {
        int size = tamanoPermitido(tamano);
        int pedida = Math.max(pagina, 1);
        Page<CargaEstudiantes> page = paginaDe(direccionId, pedida, size);
        if (page.getTotalElements() > 0 && pedida > page.getTotalPages()) {
            page = paginaDe(direccionId, page.getTotalPages(), size);
        }
        int paginaSegura = page.getNumber() + 1;
        long total = page.getTotalElements();
        int totalPaginas = total == 0 ? 1 : page.getTotalPages();
        Map<Long, Long> vigentes = contarVigentes(page.getContent());
        List<Fila> filas = new ArrayList<>();
        for (CargaEstudiantes carga : page.getContent()) {
            boolean puede = vigentes.getOrDefault(carga.getId(), 0L) > 0;
            String fechaDeshecha = carga.getFechaDeshecha() != null
                    ? carga.getFechaDeshecha().format(FECHA_HORA)
                    : null;
            filas.add(new Fila(
                    carga.getId(),
                    carga.getFecha().format(FECHA_HORA),
                    carga.getNombreArchivo(),
                    carga.getExitosos(),
                    carga.getFallidos(),
                    carga.getEstado().getEtiqueta(),
                    carga.getEstado().name(),
                    fechaDeshecha,
                    puede,
                    archivoErroresDisponible(carga),
                    mensajeConfirmar(carga)));
        }
        int desde = total == 0 ? 0 : (paginaSegura - 1) * size + 1;
        int hasta = (int) Math.min(total, (long) paginaSegura * size);
        return new Historial(filas, paginaSegura, size, total, desde, hasta, totalPaginas);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Detalle detalle(Long direccionId, Long cargaId) {
        CargaEstudiantes carga = obtener(direccionId, cargaId);
        Map<Long, Long> vigentes = contarVigentes(List.of(carga));
        boolean puede = vigentes.getOrDefault(carga.getId(), 0L) > 0;
        boolean archivo = archivoErroresDisponible(carga);
        String quien = carga.getRealizadoPor() != null && carga.getRealizadoPor().getNombre() != null
                ? carga.getRealizadoPor().getNombre()
                : "—";
        List<Linea> estudiantes = new ArrayList<>();
        for (CargaEstudianteMatricula link : matriculaLinkRepository.findByCargaIdOrderByIdAsc(cargaId)) {
            estudiantes.add(new Linea(
                    link.getNombre(),
                    mostrar(link.getCedula()),
                    link.getAnioMatricula() == null ? "—" : String.valueOf(link.getAnioMatricula()),
                    situacionMatricula(link)));
        }
        List<Linea> encargados = new ArrayList<>();
        for (CargaEstudianteEncargado link : encargadoRepository.findByCargaIdOrderByIdAsc(cargaId)) {
            encargados.add(new Linea(link.getNombre(), mostrar(link.getCedula()), "", situacionEncargado(link)));
        }
        String fechaDeshecha = carga.getFechaDeshecha() != null
                ? carga.getFechaDeshecha().format(FECHA_HORA)
                : null;
        return new Detalle(
                carga.getId(),
                carga.getFecha().format(FECHA_HORA),
                fechaDeshecha,
                carga.getNombreArchivo(),
                quien,
                carga.getExitosos(),
                carga.getFallidos(),
                carga.getEstado().getEtiqueta(),
                carga.getEstado().name(),
                puede,
                archivo,
                nota(carga, puede, archivo),
                mensajeConfirmar(carga),
                carga.getResumenDeshacer(),
                estudiantes,
                encargados);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ArchivoErrores leerErrores(Long direccionId, Long cargaId) {
        CargaEstudiantes carga = obtener(direccionId, cargaId);
        if (carga.getRutaErrores() == null || !Files.exists(almacenamientoService.resolver(carga.getRutaErrores()))) {
            throw new IllegalArgumentException("El archivo de errores de esta carga ya no está disponible.");
        }
        try {
            byte[] bytes = Files.readAllBytes(almacenamientoService.resolver(carga.getRutaErrores()));
            String nombre = carga.getNombreArchivoErrores() != null
                    ? carga.getNombreArchivoErrores()
                    : "errores-carga.xlsx";
            return new ArchivoErrores(nombre, bytes);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo abrir el archivo de errores. Inténtalo de nuevo.");
        }
    }

    public Resultado importar(Long direccionId, Long usuarioId, MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            return new Resultado(null, "Selecciona un archivo Excel (.xlsx) para importar.", true, false);
        }
        String nombre = nombreVisible(archivo.getOriginalFilename());
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            return new Resultado(null,
                    "El archivo tiene que ser Excel .xlsx. Descarga la plantilla y llena esa.",
                    true, false);
        }
        if (archivo.getSize() > MAX_BYTES) {
            return new Resultado(null,
                    "El archivo pesa más de 5 MB. Divídelo en archivos más pequeños e impórtalos por partes.",
                    true, false);
        }
        Direccion direccion = direccionRepository.findByIdWithInstitucion(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada."));
        if (almacenamientoService.carpetaInstitucionOpcional(direccion) == null) {
            return new Resultado(null,
                    "La institución no tiene cédula. Regístrala antes de importar, porque ahí se guarda el archivo de errores.",
                    true, false);
        }
        List<Integer> anios = estudiantePeriodoService.listarAniosConfigurados(direccionId);
        if (anios.isEmpty()) {
            return new Resultado(null,
                    "Esta sede no tiene un período configurado. Créalo en Configuración académica y vuelve a importar.",
                    true, false);
        }

        CargaEstudiantesExcel.ResultadoLectura lectura;
        try {
            lectura = CargaEstudiantesExcel.leer(new ByteArrayInputStream(archivo.getBytes()));
        } catch (Exception e) {
            log.warn("No se pudo leer el Excel de carga de estudiantes: {}", e.getMessage());
            return new Resultado(null,
                    "No se pudo leer el archivo. Descarga la plantilla, ábrela en Excel y guárdala de nuevo como .xlsx.",
                    true, false);
        }
        if (lectura.errorFormato() != null) {
            return new Resultado(null, lectura.errorFormato(), true, false);
        }

        Contexto contexto = new Contexto(new HashSet<>(anios),
                nivelRepository.findByDireccionIdOrderByGradoAscSeccionAsc(direccionId),
                ubicaciones());
        cargarAbiertas(direccionId, contexto);

        Long cargaId = tx.execute(status -> {
            CargaEstudiantes carga = new CargaEstudiantes();
            carga.setDireccion(direccion);
            if (usuarioId != null) {
                usuarioRepository.findById(usuarioId).ifPresent(carga::setRealizadoPor);
            }
            carga.setNombreArchivo(nombre);
            carga.setFecha(LocalDateTime.now());
            carga.setExitosos(0);
            carga.setFallidos(0);
            carga.setEstado(EstadoCargaEstudiantes.APLICADA);
            return cargaRepository.save(carga).getId();
        });

        int exitosos = 0;
        List<CargaEstudiantesExcel.Fila> fallidas = new ArrayList<>();
        for (CargaEstudiantesExcel.Fila fila : lectura.filas()) {
            List<String> errores = new ArrayList<>();
            DatosFila datos = interpretar(fila, errores, contexto);
            if (!errores.isEmpty()) {
                fila.setError(textoError(fila.getNumero(), errores));
                fallidas.add(fila);
                continue;
            }
            try {
                tx.executeWithoutResult(status -> guardarFila(cargaId, direccionId, datos));
                contexto.recordar(datos);
                exitosos++;
            } catch (RuntimeException e) {
                log.warn("Fila {} de la carga {} no se guardó: {}", fila.getNumero(), cargaId, e.getMessage());
                fila.setError("Fila " + fila.getNumero() + ": " + mensajeDe(e));
                fallidas.add(fila);
            }
        }
        boolean archivoListo = finalizar(cargaId, direccion, nombre, exitosos, fallidas);
        String mensaje = mensajeImportacion(exitosos, fallidas.size(), archivoListo);
        return new Resultado(cargaId, mensaje, exitosos == 0, archivoListo);
    }

    public String deshacer(Long direccionId, Long cargaId) {
        try {
            return tx.execute(status -> deshacerEnTx(direccionId, cargaId));
        } catch (RuntimeException e) {
            IllegalArgumentException propia = buscar(e, IllegalArgumentException.class);
            if (propia != null && propia != e) {
                throw propia;
            }
            if (propia != null) {
                throw propia;
            }
            if (buscar(e, DataIntegrityViolationException.class) != null) {
                throw new IllegalArgumentException(
                        "No se pudo deshacer la carga porque un encargado quedó ligado a otros registros. No se quitó nada.");
            }
            log.error("Error al deshacer la carga {}", cargaId, e);
            throw new IllegalArgumentException("No se pudo deshacer la carga. Inténtalo de nuevo.");
        }
    }

    private String deshacerEnTx(Long direccionId, Long cargaId) {
        CargaEstudiantes carga = obtener(direccionId, cargaId);
        if (carga.getEstado() == EstadoCargaEstudiantes.DESHECHA) {
            throw new IllegalArgumentException("Esta carga ya se deshizo.");
        }
        int quitados = 0;
        int conservados = 0;
        for (CargaEstudianteMatricula link : matriculaLinkRepository.findByCargaIdOrderByIdAsc(cargaId)) {
            if (!CargaEstudianteMatricula.CREADO.equals(link.getResultado()) || link.getMatriculaId() == null) {
                continue;
            }
            MatriculaEstudiante matricula = matriculaRepository.findById(link.getMatriculaId()).orElse(null);
            if (matricula != null && matricula.esBorradorMatricula()
                    && matricula.getDireccion() != null
                    && direccionId.equals(matricula.getDireccion().getId())) {
                Long matriculaId = matricula.getId();
                link.setMatriculaId(null);
                link.setResultado(CargaEstudianteMatricula.DESHECHO);
                matriculaLinkRepository.saveAndFlush(link);
                matriculaEstudianteService.eliminar(direccionId, matriculaId);
                quitados++;
            } else {
                link.setResultado(CargaEstudianteMatricula.CONSERVADO);
                conservados++;
            }
        }
        int encargadosQuitados = 0;
        int encargadosConservados = 0;
        for (CargaEstudianteEncargado link : encargadoRepository.findByCargaIdOrderByIdAsc(cargaId)) {
            if (!CargaEstudianteEncargado.CREADO.equals(link.getResultado()) || link.getUsuarioId() == null) {
                continue;
            }
            Long usuarioId = link.getUsuarioId();
            boolean ligado = matriculaRepository.contarPorPadreId(usuarioId) > 0
                    || usuarioRepository.contarEstudiantesDePadre(usuarioId) > 0;
            Usuario padre = usuarioRepository.findById(usuarioId).orElse(null);
            boolean enSede = padre != null && padre.getDirecciones().stream()
                    .anyMatch(d -> direccionId.equals(d.getId()));
            if (ligado || !enSede) {
                link.setResultado(CargaEstudianteEncargado.CONSERVADO);
                encargadosConservados++;
                continue;
            }
            link.setUsuarioId(null);
            link.setResultado(CargaEstudianteEncargado.ELIMINADO);
            encargadoRepository.saveAndFlush(link);
            personalService.eliminar(direccionId, usuarioId);
            encargadosQuitados++;
        }
        carga.setEstado(conservados > 0 ? EstadoCargaEstudiantes.PARCIAL : EstadoCargaEstudiantes.DESHECHA);
        carga.setFechaDeshecha(LocalDateTime.now());
        String resumen = resumenDeshacer(quitados, conservados, encargadosQuitados, encargadosConservados);
        carga.setResumenDeshacer(cortar(resumen, 1000));
        cargaRepository.save(carga);
        log.info("Carga {} deshecha: borradores={}, conservados={}", cargaId, quitados, conservados);
        return resumen;
    }

    private boolean finalizar(Long cargaId, Direccion direccion, String nombre, int exitosos,
            List<CargaEstudiantesExcel.Fila> fallidas) {
        String rutaGuardada = null;
        String archivoGuardado = null;
        if (!fallidas.isEmpty()) {
            try {
                byte[] bytes = CargaEstudiantesExcel.errores(fallidas);
                String nombreArchivo = nombreErrores(nombre);
                rutaGuardada = almacenamientoService.guardarBytes(
                        bytes, nombreArchivo, direccion, "cargas-estudiantes");
                archivoGuardado = nombreArchivo;
            } catch (RuntimeException | IOException e) {
                log.error("No se pudo guardar el archivo de errores de la carga {}", cargaId, e);
            }
        }
        String ruta = rutaGuardada;
        String archivo = archivoGuardado;
        tx.executeWithoutResult(status -> {
            CargaEstudiantes carga = cargaRepository.findById(cargaId)
                    .orElseThrow(() -> new IllegalArgumentException("No se encontró la carga."));
            carga.setExitosos(exitosos);
            carga.setFallidos(fallidas.size());
            carga.setRutaErrores(ruta);
            carga.setNombreArchivoErrores(archivo);
            cargaRepository.save(carga);
        });
        return rutaGuardada != null;
    }

    private void guardarFila(Long cargaId, Long direccionId, DatosFila datos) {
        Rol rolPadre = personalService.obtenerRolPorNombre(ROL_PADRE);
        List<Long> padreIds = new ArrayList<>();
        List<EncargadoGuardado> creados = new ArrayList<>();
        for (EncargadoDatos enc : datos.encargados) {
            exigirUsuarioNuevo(enc.cedula, enc.email, enc.usuario, "El " + enc.etiqueta);
            Usuario padre = personalService.guardar(direccionId, null, enc.nombre, enc.email, enc.usuario,
                    enc.cedula, enc.password, true, List.of(rolPadre.getId()));
            if (enc.telefono != null) {
                personalService.guardarTelefonosPadre(direccionId, padre.getId(),
                        List.of(enc.telefono), List.of(enc.tipoTelefono));
            }
            padreIds.add(padre.getId());
            creados.add(new EncargadoGuardado(padre.getId(), padre.getNombre(), enc.cedula));
        }
        MatriculaEstudiante matricula = matriculaEstudianteService.guardarBorrador(
                direccionId, null, null,
                datos.primerNombre, datos.segundoNombre, datos.primerApellido, datos.segundoApellido,
                datos.cedula, datos.email, datos.usuario, datos.password,
                datos.nivelId, datos.anio, true,
                padreIds.isEmpty() ? null : padreIds,
                datos.complementarios, false);
        CargaEstudiantes carga = cargaRepository.findById(cargaId)
                .orElseThrow(() -> new IllegalArgumentException("No se encontró la carga."));
        matricula.setCargaEstudiantes(carga);
        matriculaRepository.save(matricula);

        CargaEstudianteMatricula link = new CargaEstudianteMatricula();
        link.setCarga(carga);
        link.setMatriculaId(matricula.getId());
        link.setNombre(matricula.getNombre());
        link.setCedula(matricula.getCedula());
        link.setAnioMatricula(matricula.getAnioMatricula());
        matriculaLinkRepository.save(link);
        for (EncargadoGuardado creado : creados) {
            CargaEstudianteEncargado linkEnc = new CargaEstudianteEncargado();
            linkEnc.setCarga(carga);
            linkEnc.setUsuarioId(creado.id());
            linkEnc.setNombre(creado.nombre());
            linkEnc.setCedula(creado.cedula());
            encargadoRepository.save(linkEnc);
        }
    }

    private DatosFila interpretar(CargaEstudiantesExcel.Fila fila, List<String> errores, Contexto ctx) {
        DatosFila datos = new DatosFila();
        datos.primerNombre = parte(fila, CargaEstudiantesExcel.PRIMER_NOMBRE, true, "El primer nombre", errores);
        datos.segundoNombre = parte(fila, CargaEstudiantesExcel.SEGUNDO_NOMBRE, false, "El segundo nombre", errores);
        datos.primerApellido = parte(fila, CargaEstudiantesExcel.PRIMER_APELLIDO, true, "El primer apellido", errores);
        datos.segundoApellido = parte(fila, CargaEstudiantesExcel.SEGUNDO_APELLIDO, false, "El segundo apellido", errores);
        datos.cedula = cedula(fila.valor(CargaEstudiantesExcel.CEDULA), true, "La cédula", errores);
        datos.anio = periodo(fila.valor(CargaEstudiantesExcel.PERIODO), ctx, errores);
        datos.email = correo(fila.valor(CargaEstudiantesExcel.CORREO), false, "El correo del estudiante", errores);
        datos.usuario = usuario(fila.valor(CargaEstudiantesExcel.USUARIO), false, "El usuario del estudiante", errores);
        datos.password = secreto(fila.valor(CargaEstudiantesExcel.CONTRASENA), false, "La contraseña del estudiante", errores);

        datos.complementarios = new DatosComplementariosEstudianteDTO();
        datos.complementarios.setFechaNacimiento(fecha(fila.valor(CargaEstudiantesExcel.FECHA_NACIMIENTO),
                "La fecha de nacimiento", true, errores));
        datos.complementarios.setGenero(genero(fila.valor(CargaEstudiantesExcel.GENERO), errores));
        datos.complementarios.setNacionalidad(limite(fila.valor(CargaEstudiantesExcel.NACIONALIDAD), 80,
                "La nacionalidad", errores));
        datos.complementarios.setTelefono(limite(fila.valor(CargaEstudiantesExcel.CELULAR), 30,
                "El celular del estudiante", errores));
        aplicarUbicacion(fila, datos.complementarios, ctx, errores);
        datos.complementarios.setDireccionExacta(limite(fila.valor(CargaEstudiantesExcel.DIRECCION), 300,
                "La dirección exacta", errores));
        Integer grado = nivel(fila.valor(CargaEstudiantesExcel.NIVEL), errores);
        datos.nivelId = seccion(fila.valor(CargaEstudiantesExcel.SECCION), grado, ctx, errores);
        if (datos.nivelId != null && grado == null) {
            grado = ctx.gradoDe(datos.nivelId);
        }
        datos.complementarios.setGradoIngreso(grado);
        datos.complementarios.setAproboPruebaEstandarizada(
                prueba(fila.valor(CargaEstudiantesExcel.PRUEBA), errores));
        datos.complementarios.setEsPlanNacional(siNo(fila.valor(CargaEstudiantesExcel.PLAN_NACIONAL),
                "Plan nacional", errores));
        datos.complementarios.setCentroProcedencia(limite(fila.valor(CargaEstudiantesExcel.CENTRO), 150,
                "El centro de procedencia", errores));
        datos.complementarios.setAutorizaUsoImagen(siNo(fila.valor(CargaEstudiantesExcel.IMAGEN),
                "Autoriza uso de imagen", errores));
        datos.complementarios.setPoseeApoyoCurricular(siNo(fila.valor(CargaEstudiantesExcel.APOYO),
                "Apoyo curricular", errores));
        datos.complementarios.setBecado(siNo(fila.valor(CargaEstudiantesExcel.BECADO), "Becado", errores));
        datos.complementarios.setEnfermedad(limite(fila.valor(CargaEstudiantesExcel.ENFERMEDAD), 300,
                "La enfermedad", errores));
        datos.complementarios.setMedicamentos(limite(fila.valor(CargaEstudiantesExcel.MEDICAMENTOS), 300,
                "Los medicamentos", errores));
        datos.complementarios.setNumeroPoliza(limite(fila.valor(CargaEstudiantesExcel.POLIZA), 60,
                "El número de póliza", errores));
        datos.complementarios.setPolizaRige(fecha(fila.valor(CargaEstudiantesExcel.POLIZA_RIGE),
                "La fecha en que rige la póliza", false, errores));
        datos.complementarios.setPolizaVence(fecha(fila.valor(CargaEstudiantesExcel.POLIZA_VENCE),
                "La fecha en que vence la póliza", false, errores));
        if (datos.complementarios.getPolizaRige() != null && datos.complementarios.getPolizaVence() != null
                && datos.complementarios.getPolizaVence().isBefore(datos.complementarios.getPolizaRige())) {
            errores.add("La fecha de vencimiento de la póliza no puede ser anterior a la fecha de inicio.");
        }

        datos.encargados.add(encargado(fila, 1, CargaEstudiantesExcel.ENC1_NOMBRE, CargaEstudiantesExcel.ENC1_CEDULA,
                CargaEstudiantesExcel.ENC1_CORREO, CargaEstudiantesExcel.ENC1_USUARIO,
                CargaEstudiantesExcel.ENC1_CONTRASENA, CargaEstudiantesExcel.ENC1_TELEFONO,
                CargaEstudiantesExcel.ENC1_TIPO, errores));
        datos.encargados.add(encargado(fila, 2, CargaEstudiantesExcel.ENC2_NOMBRE, CargaEstudiantesExcel.ENC2_CEDULA,
                CargaEstudiantesExcel.ENC2_CORREO, CargaEstudiantesExcel.ENC2_USUARIO,
                CargaEstudiantesExcel.ENC2_CONTRASENA, CargaEstudiantesExcel.ENC2_TELEFONO,
                CargaEstudiantesExcel.ENC2_TIPO, errores));
        datos.encargados.removeIf(enc -> enc == null);

        if (datos.cedula != null && datos.anio != null) {
            validarCruces(datos, ctx, errores);
        }
        return datos;
    }

    private void validarCruces(DatosFila datos, Contexto ctx, List<String> errores) {
        String compacta = compactar(datos.cedula);
        if (ctx.cedulasCarga.contains(compacta)) {
            errores.add("El estudiante ya viene en este archivo (cédula " + datos.cedula + "). Verifica los datos.");
        } else {
            String existente = describirEstudianteExistente(datos.cedula, datos.anio, ctx);
            if (existente != null) {
                errores.add(existente);
            }
        }
        if (datos.email != null) {
            if (ctx.emailsCarga.contains(datos.email)) {
                errores.add("El correo del estudiante ya viene en este archivo. Verifica los datos.");
            } else if (usuarioRepository.findByEmailIgnoreCase(datos.email).isPresent()
                    || ctx.emailsAbiertos.contains(clavePeriodo(datos.email, datos.anio))) {
                errores.add("El correo del estudiante ya existe. Verifica los datos.");
            }
        }
        if (datos.usuario != null) {
            if (ctx.usuariosCarga.contains(datos.usuario)) {
                errores.add("El usuario del estudiante ya viene en este archivo. Verifica los datos.");
            } else if (usuarioRepository.findByUsuarioIgnoreCase(datos.usuario).isPresent()
                    || ctx.usuariosAbiertos.contains(clavePeriodo(datos.usuario, datos.anio))) {
                errores.add("El usuario del estudiante ya existe. Verifica los datos.");
            }
        }
        Set<String> cedulasFila = new HashSet<>();
        Set<String> correosFila = new HashSet<>();
        Set<String> usuariosFila = new HashSet<>();
        cedulasFila.add(compacta);
        if (datos.email != null) {
            correosFila.add(datos.email);
        }
        if (datos.usuario != null) {
            usuariosFila.add(datos.usuario);
        }
        for (EncargadoDatos enc : datos.encargados) {
            String cedulaEnc = compactar(enc.cedula);
            if (!cedulaEnc.isEmpty() && !cedulasFila.add(cedulaEnc)) {
                errores.add("La cédula del " + enc.etiqueta + " se repite en la fila. Verifica los datos.");
            }
            if (!correosFila.add(enc.email)) {
                errores.add("El correo del " + enc.etiqueta + " se repite en la fila. Verifica los datos.");
            }
            if (!usuariosFila.add(enc.usuario)) {
                errores.add("El usuario del " + enc.etiqueta + " se repite en la fila. Verifica los datos.");
            }
            String ya = describirEncargadoExistente(enc, ctx);
            if (ya != null) {
                errores.add(ya);
            }
        }
    }

    private String describirEstudianteExistente(String cedula, Integer anio, Contexto ctx) {
        String compacta = compactar(cedula);
        if (ctx.cedulasAbiertas.contains(clavePeriodo(compacta, anio))) {
            return "El estudiante ya existe: hay una prematrícula o un borrador con la cédula " + cedula
                    + " para el período " + anio + ". Verifica los datos.";
        }
        Usuario usuario = buscarPorCedula(cedula);
        if (usuario == null) {
            return null;
        }
        boolean esEstudiante = usuario.getRoles().stream().anyMatch(r -> ROL_ESTUDIANTE.equals(r.getNombre()));
        if (esEstudiante) {
            return "El estudiante ya existe (cédula " + cedula
                    + "). Verifica los datos. Si ya está en Expedientes, la renovación se hace desde Matrícula.";
        }
        return "La cédula " + cedula + " ya pertenece a otra persona. Verifica los datos.";
    }

    private String describirEncargadoExistente(EncargadoDatos enc, Contexto ctx) {
        String compacta = compactar(enc.cedula);
        if (!compacta.isEmpty() && ctx.cedulasCarga.contains(compacta)) {
            return "El " + enc.etiqueta + " ya se registró en esta misma carga (cédula " + enc.cedula
                    + "). Verifica los datos. Si es el encargado de otro estudiante del archivo, deja vacíos sus datos en esta fila y vincúlalo después en Matrícula.";
        }
        if (ctx.emailsCarga.contains(enc.email) || ctx.usuariosCarga.contains(enc.usuario)) {
            return "El " + enc.etiqueta
                    + " ya se registró en esta misma carga. Verifica los datos. Si es el encargado de otro estudiante del archivo, deja vacíos sus datos en esta fila y vincúlalo después en Matrícula.";
        }
        if (!compacta.isEmpty() && contieneClave(ctx.cedulasAbiertas, compacta)) {
            return "El " + enc.etiqueta + " ya existe (cédula " + enc.cedula
                    + " en una matrícula abierta). Verifica los datos.";
        }
        if (contieneClave(ctx.emailsAbiertos, enc.email) || contieneClave(ctx.usuariosAbiertos, enc.usuario)) {
            return "El " + enc.etiqueta + " ya existe (correo o usuario en una matrícula abierta). Verifica los datos.";
        }
        String ocupado = describirUsuarioOcupado(enc.cedula, enc.email, enc.usuario);
        if (ocupado == null) {
            return null;
        }
        return "El " + enc.etiqueta + " ya existe (" + ocupado + "). Verifica los datos.";
    }

    private void exigirUsuarioNuevo(String cedula, String email, String usuario, String etiqueta) {
        String ocupado = describirUsuarioOcupado(cedula, email, usuario);
        if (ocupado != null) {
            throw new IllegalArgumentException(etiqueta + " ya existe (" + ocupado + "). Verifica los datos.");
        }
    }

    private String describirUsuarioOcupado(String cedula, String email, String usuario) {
        if (cedula != null && !cedula.isBlank() && buscarPorCedula(cedula) != null) {
            return "cédula " + cedula.trim();
        }
        if (email != null && usuarioRepository.findByEmailIgnoreCase(email).isPresent()) {
            return "correo " + email;
        }
        if (usuario != null && usuarioRepository.findByUsuarioIgnoreCase(usuario).isPresent()) {
            return "usuario " + usuario;
        }
        return null;
    }

    private Usuario buscarPorCedula(String cedula) {
        if (cedula == null || cedula.isBlank()) {
            return null;
        }
        Optional<Usuario> exacta = usuarioRepository.findByCedula(cedula.trim());
        if (exacta.isPresent()) {
            return exacta.get();
        }
        String compacta = compactar(cedula);
        if (compacta.isEmpty()) {
            return null;
        }
        return usuarioRepository.findIdByCedulaCompacta(compacta)
                .flatMap(usuarioRepository::findById)
                .orElse(null);
    }

    private void cargarAbiertas(Long direccionId, Contexto ctx) {
        for (MatriculaEstudiante matricula : matriculaRepository.findAllByDireccionIdAndEstadoIn(direccionId, ABIERTOS)) {
            if (matricula.getCedula() != null && matricula.getAnioMatricula() != null) {
                ctx.cedulasAbiertas.add(clavePeriodo(compactar(matricula.getCedula()), matricula.getAnioMatricula()));
            }
            if (matricula.getEmail() != null && matricula.getAnioMatricula() != null) {
                ctx.emailsAbiertos.add(clavePeriodo(matricula.getEmail().toLowerCase(Locale.ROOT), matricula.getAnioMatricula()));
            }
            if (matricula.getUsuario() != null && matricula.getAnioMatricula() != null) {
                ctx.usuariosAbiertos.add(clavePeriodo(matricula.getUsuario().toLowerCase(Locale.ROOT), matricula.getAnioMatricula()));
            }
        }
    }

    private EncargadoDatos encargado(CargaEstudiantesExcel.Fila fila, int numero, String nombreClave, String cedulaClave,
            String correoClave, String usuarioClave, String claveClave, String telefonoClave, String tipoClave,
            List<String> errores) {
        String etiqueta = "encargado " + numero;
        String nombre = fila.valor(nombreClave);
        String cedula = fila.valor(cedulaClave);
        String correo = fila.valor(correoClave);
        String usuario = fila.valor(usuarioClave);
        String clave = fila.valor(claveClave);
        String telefono = fila.valor(telefonoClave);
        String tipo = fila.valor(tipoClave);
        boolean presente = !nombre.isBlank() || !cedula.isBlank() || !correo.isBlank() || !usuario.isBlank()
                || !clave.isBlank() || !telefono.isBlank() || !tipo.isBlank();
        if (!presente) {
            return null;
        }
        EncargadoDatos datos = new EncargadoDatos();
        datos.etiqueta = etiqueta;
        if (nombre.isBlank()) {
            errores.add("Al " + etiqueta + " le falta el nombre.");
        } else if (nombre.trim().length() > 100) {
            errores.add("El nombre del " + etiqueta + " no puede superar los 100 caracteres.");
        } else {
            datos.nombre = nombre.trim();
        }
        datos.cedula = cedula(cedula, false, "La cédula del " + etiqueta, errores);
        datos.email = correo(correo, true, "El correo del " + etiqueta, errores);
        datos.usuario = usuario(usuario, true, "El usuario del " + etiqueta, errores);
        datos.password = secreto(clave, true, "La contraseña del " + etiqueta, errores);
        if (!telefono.isBlank() && telefono.trim().length() > 30) {
            errores.add("El teléfono del " + etiqueta + " no puede superar los 30 caracteres.");
        } else if (!telefono.isBlank()) {
            datos.telefono = telefono.trim();
        }
        if (!tipo.isBlank()) {
            String canonico = tipoTelefono(tipo);
            if (canonico == null) {
                errores.add("El tipo de teléfono del " + etiqueta + " debe ser Celular, Trabajo, Casa o Emergencia.");
            } else if (datos.telefono == null) {
                errores.add("Indicaste el tipo de teléfono del " + etiqueta + " pero no el número.");
            } else {
                datos.tipoTelefono = canonico;
            }
        } else if (datos.telefono != null) {
            datos.tipoTelefono = "Celular";
        }
        if (datos.nombre == null || datos.email == null || datos.usuario == null || datos.password == null) {
            return null;
        }
        return datos;
    }

    private void aplicarUbicacion(CargaEstudiantesExcel.Fila fila, DatosComplementariosEstudianteDTO dto,
            Contexto ctx, List<String> errores) {
        String provincia = fila.valor(CargaEstudiantesExcel.PROVINCIA);
        String canton = fila.valor(CargaEstudiantesExcel.CANTON);
        String distrito = fila.valor(CargaEstudiantesExcel.DISTRITO);
        if (provincia.isBlank() && canton.isBlank() && distrito.isBlank()) {
            return;
        }
        if (ctx.ubicaciones == null) {
            errores.add("No se pudo validar la provincia. Déjala vacía, junto con el cantón y el distrito, e inténtalo de nuevo.");
            return;
        }
        if (provincia.isBlank()) {
            errores.add("Para indicar cantón o distrito primero elige la provincia.");
            return;
        }
        String provinciaOk = ctx.ubicaciones.provincia(provincia);
        if (provinciaOk == null) {
            errores.add("La provincia «" + provincia + "» no es válida. Usa una de la lista de la plantilla.");
            return;
        }
        dto.setProvincia(provinciaOk);
        if (canton.isBlank() && !distrito.isBlank()) {
            errores.add("Para indicar el distrito primero elige el cantón.");
            return;
        }
        if (canton.isBlank()) {
            return;
        }
        String cantonOk = ctx.ubicaciones.canton(provinciaOk, canton);
        if (cantonOk == null) {
            errores.add("El cantón «" + canton + "» no pertenece a " + provinciaOk + ".");
            return;
        }
        dto.setCanton(cantonOk);
        if (distrito.isBlank()) {
            return;
        }
        String distritoOk = ctx.ubicaciones.distrito(provinciaOk, cantonOk, distrito);
        if (distritoOk == null) {
            errores.add("El distrito «" + distrito + "» no pertenece a " + cantonOk + ".");
            return;
        }
        dto.setDistrito(distritoOk);
    }

    private Long seccion(String texto, Integer grado, Contexto ctx, List<String> errores) {
        if (texto.isBlank()) {
            return null;
        }
        String buscada = fold(texto);
        List<NivelAcademico> coinciden = new ArrayList<>();
        List<NivelAcademico> inactivas = new ArrayList<>();
        for (NivelAcademico nivel : ctx.niveles) {
            if (grado != null && !grado.equals(nivel.getGrado())) {
                continue;
            }
            String seccion = fold(nivel.getSeccion());
            String completo = fold(nivel.getGrado() + nivel.getSeccion());
            if (!buscada.equals(seccion) && !buscada.equals(completo)) {
                continue;
            }
            if (Boolean.TRUE.equals(nivel.getActivo())) {
                coinciden.add(nivel);
            } else {
                inactivas.add(nivel);
            }
        }
        if (coinciden.size() == 1) {
            return coinciden.get(0).getId();
        }
        if (coinciden.size() > 1) {
            errores.add("Hay más de una sección «" + texto.trim() + "». Indica el nivel (1 a 12) para saber cuál es.");
            return null;
        }
        if (!inactivas.isEmpty()) {
            errores.add("La sección «" + texto.trim() + "» está inactiva. Actívala en Configuración académica o elige otra.");
            return null;
        }
        if (grado == null) {
            errores.add("No encontré la sección «" + texto.trim()
                    + "» en esta sede. Revisa el nombre o indica el nivel.");
        } else {
            errores.add("No encontré la sección «" + texto.trim() + "» para el nivel " + grado
                    + ". Revisa el nombre en Configuración académica o déjala vacía.");
        }
        return null;
    }

    private static Integer nivel(String texto, List<String> errores) {
        if (texto.isBlank()) {
            return null;
        }
        String digitos = texto.replaceAll("[^0-9]", "");
        if (digitos.isEmpty()) {
            errores.add("El nivel debe ser un número del 1 al 12.");
            return null;
        }
        int grado;
        try {
            grado = Integer.parseInt(digitos);
        } catch (NumberFormatException e) {
            errores.add("El nivel debe ser un número del 1 al 12.");
            return null;
        }
        if (grado < 1 || grado > 12) {
            errores.add("El nivel debe ser un número del 1 al 12.");
            return null;
        }
        return grado;
    }

    private static String parte(CargaEstudiantesExcel.Fila fila, String clave, boolean obligatoria, String etiqueta,
            List<String> errores) {
        String valor = fila.valor(clave).trim();
        if (valor.isEmpty()) {
            if (obligatoria) {
                errores.add(etiqueta + " es obligatorio.");
            }
            return null;
        }
        if (valor.length() > 50) {
            errores.add(etiqueta + " no puede superar los 50 caracteres.");
            return null;
        }
        return valor;
    }

    private static String cedula(String texto, boolean obligatoria, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            if (obligatoria) {
                errores.add(etiqueta + " es obligatoria.");
            }
            return null;
        }
        String limpia = texto.trim();
        if (limpia.length() > 30) {
            errores.add(etiqueta + " no puede superar los 30 caracteres.");
            return null;
        }
        if (compactar(limpia).isEmpty()) {
            errores.add(etiqueta + " no es válida.");
            return null;
        }
        return limpia;
    }

    private static Integer periodo(String texto, Contexto ctx, List<String> errores) {
        if (texto.isBlank()) {
            errores.add("El período es obligatorio.");
            return null;
        }
        String limpio = texto.trim();
        if (limpio.endsWith(".0")) {
            limpio = limpio.substring(0, limpio.length() - 2);
        }
        int anio;
        try {
            anio = Integer.parseInt(limpio);
        } catch (NumberFormatException e) {
            errores.add("El período debe ser un año, por ejemplo 2026.");
            return null;
        }
        if (anio < 1990 || anio > 2100) {
            errores.add("El período debe ser un año entre 1990 y 2100.");
            return null;
        }
        if (!ctx.anios.contains(anio)) {
            errores.add("El período " + anio + " no está configurado en esta sede. Revísalo en Configuración académica.");
            return null;
        }
        return anio;
    }

    private static String correo(String texto, boolean obligatorio, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            if (obligatorio) {
                errores.add(etiqueta + " es obligatorio.");
            }
            return null;
        }
        String email = texto.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 150 || !email.contains("@") || email.startsWith("@") || email.endsWith("@")
                || email.contains(" ")) {
            errores.add(etiqueta + " no es válido.");
            return null;
        }
        return email;
    }

    private static String usuario(String texto, boolean obligatorio, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            if (obligatorio) {
                errores.add(etiqueta + " es obligatorio.");
            }
            return null;
        }
        String handle = texto.trim().toLowerCase(Locale.ROOT);
        if (handle.length() > 60) {
            errores.add(etiqueta + " no puede superar los 60 caracteres.");
            return null;
        }
        if (handle.chars().anyMatch(Character::isWhitespace)) {
            errores.add(etiqueta + " no puede tener espacios.");
            return null;
        }
        return handle;
    }

    private static String secreto(String texto, boolean obligatorio, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            if (obligatorio) {
                errores.add(etiqueta + " es obligatoria.");
            }
            return null;
        }
        if (texto.length() > 100) {
            errores.add(etiqueta + " no puede superar los 100 caracteres.");
            return null;
        }
        return texto;
    }

    private static String limite(String texto, int max, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String limpio = texto.trim();
        if (limpio.length() > max) {
            errores.add(etiqueta + " no puede superar los " + max + " caracteres.");
            return null;
        }
        return limpio;
    }

    private static LocalDate fecha(String texto, String etiqueta, boolean esNacimiento, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String valor = texto.trim();
        LocalDate fecha = null;
        for (DateTimeFormatter formato : List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("d/M/uuuu"),
                DateTimeFormatter.ofPattern("d-M-uuuu"))) {
            try {
                fecha = LocalDate.parse(valor, formato);
                break;
            } catch (DateTimeParseException ignored) {
                // Se prueba el siguiente formato.
            }
        }
        if (fecha == null) {
            errores.add(etiqueta + " debe tener el formato aaaa-mm-dd o dd/mm/aaaa.");
            return null;
        }
        if (esNacimiento && fecha.isAfter(LocalDate.now())) {
            errores.add("La fecha de nacimiento no puede ser posterior a hoy.");
            return null;
        }
        if (fecha.getYear() < 1900 || fecha.getYear() > 2100) {
            errores.add(etiqueta + " no es válida.");
            return null;
        }
        return fecha;
    }

    private static String genero(String texto, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String clave = fold(texto);
        String canonico = switch (clave) {
            case "hombre", "m", "masculino" -> "Hombre";
            case "mujer", "f", "femenino" -> "Mujer";
            case "otro" -> "Otro";
            default -> null;
        };
        if (canonico == null) {
            errores.add("El género debe ser Hombre, Mujer u Otro.");
        }
        return canonico;
    }

    private static String prueba(String texto, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String clave = fold(texto);
        String canonico = switch (clave) {
            case "si", "s" -> "Sí";
            case "no", "n" -> "No";
            case "noaplica" -> "No aplica";
            default -> null;
        };
        if (canonico == null) {
            errores.add("Aprobó prueba estandarizada debe ser Sí, No o No aplica.");
        }
        return canonico;
    }

    private static Boolean siNo(String texto, String etiqueta, List<String> errores) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String clave = fold(texto);
        if (clave.equals("si") || clave.equals("s") || clave.equals("true") || clave.equals("1")) {
            return true;
        }
        if (clave.equals("no") || clave.equals("n") || clave.equals("false") || clave.equals("0")) {
            return false;
        }
        errores.add(etiqueta + " debe ser Sí o No.");
        return null;
    }

    private static String tipoTelefono(String texto) {
        return switch (fold(texto)) {
            case "celular" -> "Celular";
            case "trabajo" -> "Trabajo";
            case "casa" -> "Casa";
            case "emergencia" -> "Emergencia";
            default -> null;
        };
    }

    private UbicacionesCostaRica ubicaciones() {
        if (ubicaciones != null || ubicacionesFallo) {
            return ubicaciones;
        }
        synchronized (this) {
            if (ubicaciones != null || ubicacionesFallo) {
                return ubicaciones;
            }
            try {
                ubicaciones = UbicacionesCostaRica.cargar();
            } catch (IOException e) {
                ubicacionesFallo = true;
                log.error("No se pudo leer el catálogo de ubicaciones", e);
            }
        }
        return ubicaciones;
    }

    private CargaEstudiantes obtener(Long direccionId, Long cargaId) {
        CargaEstudiantes carga = cargaRepository.findById(cargaId)
                .orElseThrow(() -> new IllegalArgumentException("No se encontró la carga."));
        if (carga.getDireccion() == null || !direccionId.equals(carga.getDireccion().getId())) {
            throw new IllegalArgumentException("No se encontró la carga.");
        }
        return carga;
    }

    private Map<Long, Long> contarVigentes(List<CargaEstudiantes> cargas) {
        Map<Long, Long> mapa = new LinkedHashMap<>();
        if (cargas.isEmpty()) {
            return mapa;
        }
        List<Long> ids = cargas.stream().map(CargaEstudiantes::getId).toList();
        for (Object[] fila : matriculaLinkRepository.contarBorradoresVigentes(ids)) {
            mapa.put((Long) fila[0], (Long) fila[1]);
        }
        return mapa;
    }

    private boolean archivoErroresDisponible(CargaEstudiantes carga) {
        if (carga.getRutaErrores() == null || carga.getFallidos() == null || carga.getFallidos() == 0) {
            return false;
        }
        try {
            return Files.exists(almacenamientoService.resolver(carga.getRutaErrores()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String situacionMatricula(CargaEstudianteMatricula link) {
        if (CargaEstudianteMatricula.DESHECHO.equals(link.getResultado())) {
            return "Quitado al deshacer";
        }
        if (CargaEstudianteMatricula.CONSERVADO.equals(link.getResultado())) {
            return "Se conservó";
        }
        if (link.getMatriculaId() == null) {
            return "Ya no está";
        }
        MatriculaEstudiante matricula = matriculaRepository.findById(link.getMatriculaId()).orElse(null);
        if (matricula == null) {
            return "Ya no está";
        }
        if (matricula.esBorradorMatricula()) {
            return "En borrador";
        }
        if (matricula.getEstado() == EstadoMatricula.COMPLETADA) {
            return "Pasó a Expedientes";
        }
        return "Ya no es borrador";
    }

    private String situacionEncargado(CargaEstudianteEncargado link) {
        if (CargaEstudianteEncargado.ELIMINADO.equals(link.getResultado())) {
            return "Eliminado al deshacer";
        }
        if (CargaEstudianteEncargado.CONSERVADO.equals(link.getResultado())) {
            return "Se conservó";
        }
        if (link.getUsuarioId() == null || !usuarioRepository.existsById(link.getUsuarioId())) {
            return "Ya no está";
        }
        return "Registrado";
    }

    private Page<CargaEstudiantes> paginaDe(Long direccionId, int pagina, int size) {
        return cargaRepository.findByDireccionId(
                direccionId,
                PageRequest.of(Math.max(pagina, 1) - 1, size,
                        Sort.by(Sort.Order.desc("fecha"), Sort.Order.desc("id"))));
    }

    private static String nota(CargaEstudiantes carga, boolean puedeDeshacer, boolean archivo) {
        if (carga.getEstado() == EstadoCargaEstudiantes.DESHECHA) {
            return "Carga deshecha: se eliminaron los borradores que seguían en Matrícula.";
        }
        if (carga.getEstado() == EstadoCargaEstudiantes.PARCIAL) {
            return "Deshecha parcialmente: se conservaron los estudiantes que ya pasaron a Expedientes.";
        }
        if (puedeDeshacer) {
            return "Los estudiantes quedaron en borrador de Matrícula.";
        }
        if (carga.getExitosos() != null && carga.getExitosos() == 0) {
            return archivo
                    ? "No se importó ningún estudiante. Revisa el archivo de errores y vuelve a subirlo."
                    : "No se importó ningún estudiante.";
        }
        return "Todos los estudiantes de esta carga ya salieron de borrador.";
    }

    private static String mensajeConfirmar(CargaEstudiantes carga) {
        return "Se eliminarán los borradores de matrícula de la carga #" + carga.getId()
                + " (" + carga.getNombreArchivo() + ") que sigan en Matrícula, "
                + "junto con los encargados creados sin otros vínculos. "
                + "Los registros que ya pasaron a Expedientes se conservan. Esta acción no se puede deshacer.";
    }

    private static String resumenDeshacer(int quitados, int conservados, int encargadosQuitados, int encargadosConservados) {
        if (quitados == 0 && conservados == 0) {
            return "No había borradores que quitar.";
        }
        StringBuilder texto = new StringBuilder();
        if (quitados == 0) {
            texto.append("No se quitó ningún estudiante porque ya no estaban en borrador de matrícula.");
        } else if (quitados == 1) {
            texto.append("Se quitó 1 matrícula en borrador.");
        } else {
            texto.append("Se quitaron ").append(quitados).append(" matrículas en borrador.");
        }
        if (conservados > 0) {
            texto.append(" Se conservaron ").append(conservados).append(" que ya no estaban en borrador.");
        }
        if (encargadosQuitados > 0) {
            texto.append(" Se eliminaron ").append(encargadosQuitados).append(" encargados creados en la carga.");
        }
        if (encargadosConservados > 0) {
            texto.append(" Se conservaron ").append(encargadosConservados)
                    .append(" encargados porque siguen ligados a alguien.");
        }
        return texto.toString();
    }

    private static String mensajeImportacion(int exitosos, int fallidos, boolean archivoListo) {
        if (fallidos > 0 && !archivoListo) {
            return "La carga terminó, pero no se pudo generar el archivo de errores.";
        }
        if (exitosos == 0) {
            return "No se guardó ningún estudiante. Revisa el detalle para descargar los errores.";
        }
        if (fallidos == 0) {
            return exitosos == 1
                    ? "Se importó 1 estudiante en borrador."
                    : "Se importaron " + exitosos + " estudiantes en borrador.";
        }
        return "Se importaron " + exitosos + " en borrador y "
                + fallidos + (fallidos == 1 ? " fila tuvo errores." : " filas tuvieron errores.");
    }

    private static String mensajeDe(RuntimeException e) {
        IllegalArgumentException propia = buscar(e, IllegalArgumentException.class);
        if (propia != null && propia.getMessage() != null && !propia.getMessage().isBlank()) {
            String mensaje = propia.getMessage().trim();
            if (mensaje.toLowerCase(Locale.ROOT).contains("verifica")) {
                return mensaje;
            }
            String bajo = mensaje.toLowerCase(Locale.ROOT);
            if (bajo.contains("ya existe") || bajo.contains("ya está") || bajo.contains("registrad")) {
                return mensaje + " Verifica los datos.";
            }
            return mensaje;
        }
        if (buscar(e, DataIntegrityViolationException.class) != null) {
            return "Hay un dato repetido (cédula, correo o usuario). Verifica los datos.";
        }
        return "No se pudo guardar la fila. Verifica los datos e inténtalo de nuevo.";
    }

    private static <T extends Throwable> T buscar(Throwable e, Class<T> tipo) {
        Throwable actual = e;
        while (actual != null) {
            if (tipo.isInstance(actual)) {
                return tipo.cast(actual);
            }
            actual = actual.getCause();
        }
        return null;
    }

    private static String textoError(int fila, List<String> errores) {
        return cortar("Fila " + fila + ": " + String.join(" ", errores), 1500);
    }

    private static String cortar(String texto, int max) {
        if (texto == null || texto.length() <= max) {
            return texto;
        }
        return texto.substring(0, max - 1) + "…";
    }

    private static String mostrar(String valor) {
        return valor == null || valor.isBlank() ? "—" : valor;
    }

    private static int tamanoPermitido(int tamano) {
        if (tamano == 25 || tamano == 50) {
            return tamano;
        }
        return 10;
    }

    private static String nombreVisible(String original) {
        String nombre = original == null ? "carga.xlsx" : original.trim();
        int corte = Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\'));
        if (corte >= 0) {
            nombre = nombre.substring(corte + 1);
        }
        nombre = nombre.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (nombre.isBlank()) {
            nombre = "carga.xlsx";
        }
        return cortar(nombre, 255);
    }

    private static String nombreErrores(String original) {
        String base = nombreVisible(original).replaceAll("(?i)\\.xlsx$", "");
        base = base.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        if (base.isBlank()) {
            base = "carga";
        }
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }
        return "errores-" + base + ".xlsx";
    }

    private static String compactar(String cedula) {
        if (cedula == null) {
            return "";
        }
        return Normalizer.normalize(cedula, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^0-9a-z]", "");
    }

    private static String fold(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }

    private static String clavePeriodo(String valor, Integer anio) {
        return valor + "|" + anio;
    }

    private static boolean contieneClave(Set<String> claves, String valor) {
        String prefijo = valor + "|";
        for (String clave : claves) {
            if (clave.startsWith(prefijo)) {
                return true;
            }
        }
        return false;
    }

    public record ArchivoErrores(String nombre, byte[] contenido) {
    }

    private static final class DatosFila {
        private String primerNombre;
        private String segundoNombre;
        private String primerApellido;
        private String segundoApellido;
        private String cedula;
        private Integer anio;
        private String email;
        private String usuario;
        private String password;
        private Long nivelId;
        private DatosComplementariosEstudianteDTO complementarios;
        private final List<EncargadoDatos> encargados = new ArrayList<>();
    }

    private static final class EncargadoDatos {
        private String etiqueta;
        private String nombre;
        private String cedula;
        private String email;
        private String usuario;
        private String password;
        private String telefono;
        private String tipoTelefono;
    }

    private record EncargadoGuardado(Long id, String nombre, String cedula) {
    }

    private static final class Contexto {
        private final Set<Integer> anios;
        private final List<NivelAcademico> niveles;
        private final UbicacionesCostaRica ubicaciones;
        private final Set<String> cedulasCarga = new HashSet<>();
        private final Set<String> emailsCarga = new HashSet<>();
        private final Set<String> usuariosCarga = new HashSet<>();
        private final Set<String> cedulasAbiertas = new HashSet<>();
        private final Set<String> emailsAbiertos = new HashSet<>();
        private final Set<String> usuariosAbiertos = new HashSet<>();

        private Contexto(Set<Integer> anios, List<NivelAcademico> niveles, UbicacionesCostaRica ubicaciones) {
            this.anios = anios;
            this.niveles = niveles;
            this.ubicaciones = ubicaciones;
        }

        private Integer gradoDe(Long nivelId) {
            for (NivelAcademico nivel : niveles) {
                if (nivel.getId().equals(nivelId)) {
                    return nivel.getGrado();
                }
            }
            return null;
        }

        private void recordar(DatosFila datos) {
            String compacta = compactar(datos.cedula);
            if (!compacta.isEmpty()) {
                cedulasCarga.add(compacta);
                if (datos.anio != null) {
                    cedulasAbiertas.add(clavePeriodo(compacta, datos.anio));
                }
            }
            if (datos.email != null) {
                emailsCarga.add(datos.email);
                if (datos.anio != null) {
                    emailsAbiertos.add(clavePeriodo(datos.email, datos.anio));
                }
            }
            if (datos.usuario != null) {
                usuariosCarga.add(datos.usuario);
                if (datos.anio != null) {
                    usuariosAbiertos.add(clavePeriodo(datos.usuario, datos.anio));
                }
            }
            for (EncargadoDatos enc : datos.encargados) {
                String cedulaEnc = compactar(enc.cedula);
                if (!cedulaEnc.isEmpty()) {
                    cedulasCarga.add(cedulaEnc);
                }
                emailsCarga.add(enc.email);
                usuariosCarga.add(enc.usuario);
            }
        }
    }
}
