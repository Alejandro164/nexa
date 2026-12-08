package com.chavescr.nexa.service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Year;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.DatosComplementariosEstudianteDTO;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.EstadoMatricula;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MateriaRepository;
import com.chavescr.nexa.repository.MatriculaEstudianteRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.RolRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class MatriculaEstudianteService {

    private static final Logger log = LoggerFactory.getLogger(MatriculaEstudianteService.class);
    private static final String ROL_ESTUDIANTE = "ROLE_ESTUDIANTE";
    private static final List<EstadoMatricula> ESTADOS_ABIERTOS = List.of(
            EstadoMatricula.PREMATRICULA, EstadoMatricula.BORRADOR);

    private final MatriculaEstudianteRepository matriculaRepository;
    private final DireccionRepository direccionRepository;
    private final NivelAcademicoRepository nivelAcademicoRepository;
    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final PasswordEncoder passwordEncoder;
    private final DocumentoEstudianteService documentoEstudianteService;
    private final EstudiantePeriodoService estudiantePeriodoService;
    private final MateriaRepository materiaRepository;

    public MatriculaEstudianteService(
            MatriculaEstudianteRepository matriculaRepository,
            DireccionRepository direccionRepository,
            NivelAcademicoRepository nivelAcademicoRepository,
            UsuarioRepository usuarioRepository,
            RolRepository rolRepository,
            PasswordEncoder passwordEncoder,
            DocumentoEstudianteService documentoEstudianteService,
            EstudiantePeriodoService estudiantePeriodoService,
            MateriaRepository materiaRepository) {
        this.matriculaRepository = matriculaRepository;
        this.direccionRepository = direccionRepository;
        this.nivelAcademicoRepository = nivelAcademicoRepository;
        this.usuarioRepository = usuarioRepository;
        this.rolRepository = rolRepository;
        this.passwordEncoder = passwordEncoder;
        this.documentoEstudianteService = documentoEstudianteService;
        this.estudiantePeriodoService = estudiantePeriodoService;
        this.materiaRepository = materiaRepository;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MatriculaEstudiante> listarUnificado(Long direccionId, String tipoFiltro,
            String filtro, String campo, Integer periodo) {
        String tipoNorm = normalizarFiltroTipo(tipoFiltro);
        List<MatriculaEstudiante> todos = matriculaRepository.findAllByDireccionIdAndEstadoIn(
                direccionId, ESTADOS_ABIERTOS);

        String campoNormalizado = PersonalService.normalizarCampoEstudiante(campo);
        String f = filtro == null || filtro.isBlank() ? null : normalizar(filtro.trim());

        return todos.stream()
                .filter(m -> coincideFiltroTipo(m, tipoNorm))
                .filter(m -> periodo == null || periodo.equals(m.getAnioMatricula()))
                .filter(m -> f == null || coincideBusqueda(m, f, campoNormalizado))
                .toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Integer> listarPeriodosAbiertos(Long direccionId) {
        List<MatriculaEstudiante> registros = matriculaRepository.findAllByDireccionIdAndEstadoIn(
                direccionId, ESTADOS_ABIERTOS);
        TreeSet<Integer> anios = new TreeSet<>(Comparator.reverseOrder());
        for (MatriculaEstudiante m : registros) {
            if (m.getAnioMatricula() != null) {
                anios.add(m.getAnioMatricula());
            }
        }
        Integer anioActivo = estudiantePeriodoService.anioActivo(direccionId);
        if (anioActivo != null) {
            anios.add(anioActivo);
        } else {
            anios.add(Year.now().getValue());
        }
        return new ArrayList<>(anios);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public MatriculaEstudiante obtenerAbierto(Long direccionId, Long id) {
        MatriculaEstudiante m = matriculaRepository.findByIdAndDireccionId(id, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Registro no encontrado."));
        if (m.getEstado() == EstadoMatricula.COMPLETADA) {
            throw new IllegalArgumentException("Esta matrícula ya fue completada y se encuentra en Expedientes.");
        }
        return m;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Optional<MatriculaEstudiante> buscarPrematriculaPorCedula(Long direccionId, String cedula) {
        return buscarPorEstadoYCedula(direccionId, cedula, EstadoMatricula.PREMATRICULA);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Optional<MatriculaEstudiante> buscarAbiertoPorCedula(Long direccionId, String cedula,
            boolean preferirBorrador) {
        Optional<MatriculaEstudiante> prematricula = buscarPorEstadoYCedula(
                direccionId, cedula, EstadoMatricula.PREMATRICULA);
        Optional<MatriculaEstudiante> borrador = buscarPorEstadoYCedula(
                direccionId, cedula, EstadoMatricula.BORRADOR);
        if (preferirBorrador) {
            return borrador.isPresent() ? borrador : prematricula;
        }
        return prematricula.isPresent() ? prematricula : borrador;
    }

    private Optional<MatriculaEstudiante> buscarPorEstadoYCedula(Long direccionId, String cedula,
            EstadoMatricula estado) {
        if (direccionId == null || cedula == null || cedula.isBlank() || estado == null) {
            return Optional.empty();
        }
        String buscadaCompacta = limpiarSeparadores(normalizar(cedula.trim()));
        if (buscadaCompacta.isEmpty()) {
            return Optional.empty();
        }
        return matriculaRepository.findAllByDireccionIdAndEstado(direccionId, estado)
                .stream()
                .filter(m -> Boolean.TRUE.equals(m.getActivo()))
                .filter(m -> m.getCedula() != null
                        && limpiarSeparadores(normalizar(m.getCedula())).equals(buscadaCompacta))
                .findFirst();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Optional<Usuario> buscarEstudianteParaRenovacion(Long direccionId, String cedula) {
        if (direccionId == null || cedula == null || cedula.isBlank()) {
            return Optional.empty();
        }
        String buscadaCompacta = limpiarSeparadores(normalizar(cedula.trim()));
        if (buscadaCompacta.isEmpty()) {
            return Optional.empty();
        }
        Direccion direccion = direccionRepository.findById(direccionId).orElse(null);
        if (direccion == null) {
            return Optional.empty();
        }
        List<Usuario> candidatos = direccion.getInstitucion() != null
                ? usuarioRepository.findEstudiantesPorInstitucion(direccion.getInstitucion().getId())
                : usuarioRepository.findAllByDireccionIdAndRol(direccionId, ROL_ESTUDIANTE);
        return candidatos.stream()
                .filter(u -> u.getCedula() != null
                        && limpiarSeparadores(normalizar(u.getCedula())).equals(buscadaCompacta))
                .findFirst();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MatriculaEstudiante> listarHistorialEstudiante(Long direccionId, Long estudianteId) {
        if (direccionId == null || estudianteId == null) {
            return List.of();
        }
        return matriculaRepository.findHistorialPorEstudianteYDireccion(
                estudianteId, direccionId, EstadoMatricula.COMPLETADA);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante crearPrematricula(Long direccionId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds) {
        return crearPrematricula(direccionId, null, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, padreIds, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante crearPrematricula(Long direccionId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return crearPrematricula(direccionId, null, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, padreIds, datos);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante crearPrematricula(Long direccionId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m = new MatriculaEstudiante();
        m.setDireccion(direccion);
        m.setEstado(EstadoMatricula.PREMATRICULA);
        m.setBorradorPrematricula(false);
        if (estudianteId != null) {
            m.setEstudiante(obtenerEstudianteParaRenovar(direccion, estudianteId));
        }
        aplicarDatosFormulario(direccionId, m, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, datos);
        sincronizarPadres(direccion, m, padreIds);
        MatriculaEstudiante guardado = matriculaRepository.save(m);
        log.info("Prematrícula creada: id={}, nombre={}, renovacion={}",
                guardado.getId(), guardado.getNombre(), guardado.esRenovacion());
        return guardado;
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarPrematricula(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return guardarPrematricula(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarPrematricula(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, List<Long> documentoIds) {
        return guardarPrematricula(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, documentoIds, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarPrematricula(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, List<Long> documentoIds, List<Long> materiaEspecialIds) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m;
        if (prematriculaId != null) {
            m = obtenerAbierto(direccionId, prematriculaId);
        } else {
            m = new MatriculaEstudiante();
            m.setDireccion(direccion);
        }
        m.setEstado(EstadoMatricula.PREMATRICULA);
        m.setBorradorPrematricula(false);
        if (estudianteId != null && m.getEstudiante() == null) {
            m.setEstudiante(obtenerEstudianteParaRenovar(direccion, estudianteId));
        }
        aplicarDatosFormulario(direccionId, m, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, datos);
        sincronizarPadres(direccion, m, padreIds == null ? List.of() : padreIds);
        sincronizarMateriasEspeciales(direccionId, m, materiaEspecialIds);
        List<String> faltantes = calcularDatosFaltantes(direccionId, m, documentoIds);
        if (!faltantes.isEmpty()) {
            throw new IllegalArgumentException(
                    "Para guardar la prematrícula faltan: " + String.join(", ", faltantes) + ".");
        }
        MatriculaEstudiante guardado = matriculaRepository.save(m);
        log.info("Prematrícula guardada: id={}, nombre={}, renovacion={}, actualizacion={}",
                guardado.getId(), guardado.getNombre(), guardado.esRenovacion(), prematriculaId != null);
        return guardado;
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarBorrador(Long direccionId, Long prematriculaId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds) {
        return guardarBorrador(direccionId, prematriculaId, null, primerNombre, segundoNombre, primerApellido,
                segundoApellido, cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, padreIds, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarBorrador(Long direccionId, Long prematriculaId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return guardarBorrador(direccionId, prematriculaId, null, primerNombre, segundoNombre, primerApellido,
                segundoApellido, cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, padreIds, datos);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarBorrador(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return guardarBorrador(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarBorrador(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, boolean esBorradorPrematricula) {
        return guardarBorrador(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, esBorradorPrematricula, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante guardarBorrador(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, boolean esBorradorPrematricula, List<Long> materiaEspecialIds) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m;
        if (prematriculaId != null) {
            m = obtenerAbierto(direccionId, prematriculaId);
        } else {
            m = new MatriculaEstudiante();
            m.setDireccion(direccion);
        }
        if (estudianteId != null && m.getEstudiante() == null) {
            m.setEstudiante(obtenerEstudianteParaRenovar(direccion, estudianteId));
        }
        m.setEstado(EstadoMatricula.BORRADOR);
        m.setBorradorPrematricula(esBorradorPrematricula);
        aplicarDatosFormulario(direccionId, m, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, datos);
        if (m.getCedula() == null || m.getCedula().isBlank()) {
            throw new IllegalArgumentException(
                    "Para guardar en borrador debes indicar al menos la cédula, el primer nombre, el primer apellido y el período del estudiante.");
        }
        if (padreIds != null) {
            sincronizarPadres(direccion, m, padreIds);
        }
        sincronizarMateriasEspeciales(direccionId, m, materiaEspecialIds);
        MatriculaEstudiante guardado = matriculaRepository.save(m);
        log.info("Borrador guardado: id={}, tipo={}, nombre={}, renovacion={}",
                guardado.getId(), esBorradorPrematricula ? "PREMATRICULA" : "MATRICULA",
                guardado.getNombre(), guardado.esRenovacion());
        return guardado;
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarDesdeFormulario(Long direccionId, Long prematriculaId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds) {
        return completarDesdeFormulario(direccionId, prematriculaId, null, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarDesdeFormulario(Long direccionId, Long prematriculaId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return completarDesdeFormulario(direccionId, prematriculaId, null, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarDesdeFormulario(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos) {
        return completarDesdeFormulario(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarDesdeFormulario(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, List<Long> documentoIds) {
        return completarDesdeFormulario(direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre,
                primerApellido, segundoApellido, cedula, email, usuario, rawPassword, nivelId,
                anioMatricula, activo, padreIds, datos, documentoIds, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarDesdeFormulario(Long direccionId, Long prematriculaId, Long estudianteId,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, List<Long> padreIds,
            DatosComplementariosEstudianteDTO datos, List<Long> documentoIds, List<Long> materiaEspecialIds) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m;
        if (prematriculaId != null) {
            m = obtenerAbierto(direccionId, prematriculaId);
        } else {
            m = new MatriculaEstudiante();
            m.setDireccion(direccion);
            m.setEstado(EstadoMatricula.BORRADOR);
        }
        if (estudianteId != null && m.getEstudiante() == null) {
            m.setEstudiante(obtenerEstudianteParaRenovar(direccion, estudianteId));
        }
        aplicarDatosFormulario(direccionId, m, primerNombre, segundoNombre, primerApellido, segundoApellido,
                cedula, email, usuario, rawPassword, nivelId, anioMatricula, activo, datos);
        if (padreIds != null) {
            sincronizarPadres(direccion, m, padreIds);
        }
        sincronizarMateriasEspeciales(direccionId, m, materiaEspecialIds);
        return finalizarMatricula(direccion, m, documentoIds);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario completarRegistro(Long direccionId, Long id) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        if (!Boolean.TRUE.equals(m.getActivo())) {
            throw new IllegalArgumentException("No puedes completar un registro desactivado. Actívalo primero.");
        }
        if (m.esBorradorPrematricula()) {
            throw new IllegalArgumentException(
                    "Primero debes completar la prematrícula antes de pasar el estudiante a Expedientes.");
        }
        return finalizarMatricula(direccion, m, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante completarPrematriculaBorrador(Long direccionId, Long id) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        if (!Boolean.TRUE.equals(m.getActivo())) {
            throw new IllegalArgumentException("No puedes completar un registro desactivado. Actívalo primero.");
        }
        if (!m.esBorradorPrematricula()) {
            throw new IllegalArgumentException("Este registro no es un borrador de prematrícula.");
        }
        List<String> faltantes = calcularDatosFaltantes(direccionId, m);
        if (!faltantes.isEmpty()) {
            throw new IllegalArgumentException(
                    "Para completar la prematrícula faltan: " + String.join(", ", faltantes) + ".");
        }
        m.setEstado(EstadoMatricula.PREMATRICULA);
        m.setBorradorPrematricula(false);
        MatriculaEstudiante guardado = matriculaRepository.save(m);
        log.info("Borrador de prematrícula completado a prematrícula: id={}, nombre={}",
                guardado.getId(), guardado.getNombre());
        return guardado;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<String> calcularDatosFaltantes(Long direccionId, MatriculaEstudiante m) {
        return calcularDatosFaltantes(direccionId, m, null);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<String> calcularDatosFaltantes(Long direccionId, MatriculaEstudiante m,
            List<Long> documentoIdsFormulario) {
        hidratarPartesSiFaltan(m);
        List<String> faltantes = new ArrayList<>();
        if (esVacio(m.getPrimerNombre())) {
            faltantes.add("Primer nombre");
        }
        if (esVacio(m.getPrimerApellido())) {
            faltantes.add("Primer apellido");
        }
        if (esVacio(m.getCedula())) {
            faltantes.add("Cédula de identidad");
        }
        if (m.getAnioMatricula() == null) {
            faltantes.add("Período");
        }
        if (m.getFechaNacimiento() == null) {
            faltantes.add("Fecha de nacimiento");
        }
        if (esVacio(m.getGenero())) {
            faltantes.add("Género");
        }
        if (esVacio(m.getNacionalidad())) {
            faltantes.add("Nacionalidad");
        }
        if (esVacio(m.getTelefono())) {
            faltantes.add("Número celular del estudiante");
        }
        // Correo electrónico opcional: no bloquea la matrícula ni la formalización
        // if (esVacio(m.getEmail())) {
        //     faltantes.add("Correo electrónico del estudiante");
        // }
        if (esVacio(m.getUsuario())) {
            faltantes.add("Nombre de usuario");
        }
        if (!m.esRenovacion() && !m.tienePassword()) {
            faltantes.add("Contraseña de acceso");
        }
        if (esVacio(m.getProvincia())) {
            faltantes.add("Provincia");
        }
        if (esVacio(m.getCanton())) {
            faltantes.add("Cantón");
        }
        if (esVacio(m.getDistrito())) {
            faltantes.add("Distrito");
        }
        if (esVacio(m.getDireccionExacta())) {
            faltantes.add("Dirección exacta");
        }
        if (m.getGradoIngreso() == null && m.getNivelAcademico() == null) {
            faltantes.add("Nivel al que ingresará");
        }
        if (m.getNivelAcademico() == null) {
            faltantes.add("Sección");
        }
        if (esVacio(m.getAproboPruebaEstandarizada())) {
            faltantes.add("¿Aprobó prueba estandarizada?");
        }
        if (m.getEsPlanNacional() == null) {
            faltantes.add("¿Es plan nacional?");
        }
        if (esVacio(m.getCentroProcedencia())) {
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
        // boolean tieneDocumentos = (documentoIdsFormulario != null
        // && documentoIdsFormulario.stream().anyMatch(Objects::nonNull))
        // || (m.getId() != null &&
        // !documentoEstudianteService.listarDeMatricula(direccionId,
        // m.getId()).isEmpty())
        // || (m.getEstudiante() != null && !documentoEstudianteService
        // .listarDeEstudianteEnDireccionOpcional(direccionId,
        // m.getEstudiante().getId()).isEmpty());
        // if (!tieneDocumentos) {
        // faltantes.add("Documentos adjuntos del estudiante");
        // }
        return faltantes;
    }

    private static boolean esVacio(String valor) {
        return valor == null || valor.isBlank();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> listarPadresDe(Long direccionId, Long id) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        return m.getPadres().stream()
                .sorted(Comparator.comparing(Usuario::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void vincularPadre(Long direccionId, Long id, Long padreId) {
        Direccion direccion = obtenerDireccion(direccionId);
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        Usuario padre = obtenerPadreValido(direccion, padreId);
        if (m.getPadres().stream().noneMatch(p -> p.getId().equals(padre.getId()))) {
            m.getPadres().add(padre);
            matriculaRepository.save(m);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void desvincularPadre(Long direccionId, Long id, Long padreId) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        m.getPadres().removeIf(p -> p.getId().equals(padreId));
        matriculaRepository.save(m);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Materia> listarMateriasEspecialesDe(Long direccionId, Long id) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        return m.getMateriasEspeciales().stream()
                .filter(mat -> mat.getDireccion() != null && direccionId.equals(mat.getDireccion().getId()))
                .sorted(Comparator.comparing(Materia::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void agregarMateriaEspecial(Long direccionId, Long id, Long materiaId) {
        if (materiaId == null) {
            throw new IllegalArgumentException("Selecciona una materia especial para agregar.");
        }
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        Materia materia = obtenerMateriaEspecialValida(direccionId, materiaId, false);
        if (m.getMateriasEspeciales().stream().noneMatch(mat -> mat.getId().equals(materia.getId()))) {
            m.getMateriasEspeciales().add(materia);
            matriculaRepository.save(m);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void quitarMateriaEspecial(Long direccionId, Long id, Long materiaId) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        if (m.getMateriasEspeciales().removeIf(mat -> mat.getId().equals(materiaId))) {
            matriculaRepository.save(m);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MatriculaEstudiante actualizarCampo(Long direccionId, Long id, String campo, String valor) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        Long excluirUsuarioId = m.getEstudiante() != null ? m.getEstudiante().getId() : null;
        String clave = campo == null ? "" : campo.trim();
        switch (clave) {
            case "primerNombre", "segundoNombre", "primerApellido", "segundoApellido" -> {
                hidratarPartesSiFaltan(m);
                switch (clave) {
                    case "primerNombre" -> m.setPrimerNombre(validarParteNombre(valor, true, "Primer nombre"));
                    case "segundoNombre" -> m.setSegundoNombre(validarParteNombre(valor, false, "Segundo nombre"));
                    case "primerApellido" -> m.setPrimerApellido(validarParteNombre(valor, true, "Primer apellido"));
                    case "segundoApellido" ->
                        m.setSegundoApellido(validarParteNombre(valor, false, "Segundo apellido"));
                }
                m.setNombre(PersonalService.construirNombreCompleto(
                        m.getPrimerNombre(), m.getSegundoNombre(), m.getPrimerApellido(), m.getSegundoApellido()));
            }
            case "cedula" -> {
                String cedula = normalizarOpcional(valor, 30, "La cédula no puede superar los 30 caracteres.");
                if (cedula != null) {
                    validarCedulaDisponible(direccionId, cedula, m.getId(), excluirUsuarioId, m.getAnioMatricula());
                }
                m.setCedula(cedula);
            }
            case "email" -> {
                String email = normalizarEmailOpcional(valor);
                if (email != null) {
                    validarEmailDisponible(direccionId, email, m.getId(), excluirUsuarioId, m.getAnioMatricula());
                }
                m.setEmail(email);
            }
            case "usuario" -> {
                String handle = normalizarUsuarioOpcional(valor);
                if (handle != null) {
                    validarUsuarioDisponible(direccionId, handle, m.getId(), excluirUsuarioId, m.getAnioMatricula());
                }
                m.setUsuario(handle);
            }
            case "nivelId" -> {
                if (valor == null || valor.isBlank()) {
                    m.setNivelAcademico(null);
                } else {
                    Long nivelId;
                    try {
                        nivelId = Long.valueOf(valor.trim());
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("La sección seleccionada no es válida.");
                    }
                    NivelAcademico nivel = nivelAcademicoRepository.findByIdAndDireccionId(nivelId, direccionId)
                            .orElseThrow(() -> new IllegalArgumentException("Sección no encontrada."));
                    m.setNivelAcademico(nivel);
                    m.setGradoIngreso(nivel.getGrado());
                }
            }
            case "gradoIngreso" -> {
                Integer grado = parsearGradoOpcional(valor);
                m.setGradoIngreso(grado);
                if (grado != null && m.getNivelAcademico() != null
                        && !grado.equals(m.getNivelAcademico().getGrado())) {
                    m.setNivelAcademico(null);
                }
            }
            case "fechaNacimiento" -> m.setFechaNacimiento(parsearFechaOpcional(valor, "La fecha de nacimiento"));
            case "genero" ->
                m.setGenero(normalizarOpcional(valor, 30, "El género no puede superar los 30 caracteres."));
            case "nacionalidad" ->
                m.setNacionalidad(normalizarOpcional(valor, 80, "La nacionalidad no puede superar los 80 caracteres."));
            case "telefono" ->
                m.setTelefono(normalizarOpcional(valor, 30, "El número celular no puede superar los 30 caracteres."));
            case "provincia" -> {
                String nueva = normalizarOpcional(valor, 60, "La provincia no puede superar los 60 caracteres.");
                if (!Objects.equals(nueva, m.getProvincia())) {
                    m.setProvincia(nueva);
                    m.setCanton(null);
                    m.setDistrito(null);
                }
            }
            case "canton" -> {
                String nuevo = normalizarOpcional(valor, 80, "El cantón no puede superar los 80 caracteres.");
                if (nuevo != null && (m.getProvincia() == null || m.getProvincia().isBlank())) {
                    throw new IllegalArgumentException("Define primero la provincia antes de elegir el cantón.");
                }
                if (!Objects.equals(nuevo, m.getCanton())) {
                    m.setCanton(nuevo);
                    m.setDistrito(null);
                }
            }
            case "distrito" -> {
                String nuevo = normalizarOpcional(valor, 80, "El distrito no puede superar los 80 caracteres.");
                if (nuevo != null && (m.getCanton() == null || m.getCanton().isBlank())) {
                    throw new IllegalArgumentException("Define primero el cantón antes de elegir el distrito.");
                }
                m.setDistrito(nuevo);
            }
            case "direccionExacta" -> m.setDireccionExacta(
                    normalizarOpcional(valor, 300, "La dirección exacta no puede superar los 300 caracteres."));
            case "aproboPruebaEstandarizada" -> m.setAproboPruebaEstandarizada(
                    normalizarOpcional(valor, 20,
                            "El valor de prueba estandarizada no puede superar los 20 caracteres."));
            case "esPlanNacional" -> m.setEsPlanNacional(parsearBooleanoOpcional(valor, "¿Es plan nacional?"));
            case "centroProcedencia" -> m.setCentroProcedencia(
                    normalizarOpcional(valor, 150,
                            "El centro educativo de procedencia no puede superar los 150 caracteres."));
            case "autorizaUsoImagen" ->
                m.setAutorizaUsoImagen(parsearBooleanoOpcional(valor, "Autorizo el uso de imagen"));
            case "poseeApoyoCurricular" ->
                m.setPoseeApoyoCurricular(parsearBooleanoOpcional(valor, "Posee apoyo curricular"));
            case "becado" -> m.setBecado(parsearBooleanoOpcional(valor, "Becado"));
            case "enfermedad" -> m.setEnfermedad(normalizarOpcional(valor, 300,
                    "La descripción de enfermedad no puede superar los 300 caracteres."));
            case "medicamentos" -> m.setMedicamentos(
                    normalizarOpcional(valor, 300, "Los medicamentos no pueden superar los 300 caracteres."));
            case "numeroPoliza" -> m.setNumeroPoliza(
                    normalizarOpcional(valor, 60, "El número de póliza no puede superar los 60 caracteres."));
            case "polizaRige" -> {
                LocalDate rige = parsearFechaOpcional(valor, "La fecha de inicio de póliza");
                validarRangoPoliza(rige, m.getPolizaVence());
                m.setPolizaRige(rige);
            }
            case "polizaVence" -> {
                LocalDate vence = parsearFechaOpcional(valor, "La fecha de vencimiento de póliza");
                validarRangoPoliza(m.getPolizaRige(), vence);
                m.setPolizaVence(vence);
            }
            case "anioMatricula" -> {
                if (valor == null || valor.isBlank()) {
                    throw new IllegalArgumentException("El período es obligatorio.");
                }
                int anio;
                try {
                    anio = Integer.parseInt(valor.trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("El período debe ser un año numérico válido.");
                }
                Integer anioValidado = validarAnio(anio);
                validarPeriodoRenovacionDisponible(direccionId, excluirUsuarioId, anioValidado);
                if (m.getCedula() != null) {
                    validarCedulaDisponible(direccionId, m.getCedula(), m.getId(), excluirUsuarioId, anioValidado);
                }
                m.setAnioMatricula(anioValidado);
            }
            case "activo" -> {
                if (valor == null
                        || (!"true".equalsIgnoreCase(valor.trim()) && !"false".equalsIgnoreCase(valor.trim()))) {
                    throw new IllegalArgumentException("El estado seleccionado no es válido.");
                }
                m.setActivo(Boolean.parseBoolean(valor.trim()));
            }
            case "password" -> {
                if (valor == null || valor.isBlank()) {
                    throw new IllegalArgumentException("La contraseña no puede estar vacía.");
                }
                m.setPasswordHash(passwordEncoder.encode(valor));
            }
            default -> throw new IllegalArgumentException("El campo seleccionado no se puede editar.");
        }
        return matriculaRepository.save(m);
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminar(Long direccionId, Long id) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        documentoEstudianteService.eliminarDeMatricula(direccionId, m.getId());
        m.getPadres().clear();
        m.getMateriasEspeciales().clear();
        matriculaRepository.saveAndFlush(m);
        matriculaRepository.delete(m);
        log.info("Registro {} eliminado permanentemente: id={}, nombre={}",
                m.getEstado(), id, m.getNombre());
    }

    @Transactional(rollbackFor = Exception.class)
    public void toggleActivo(Long direccionId, Long id) {
        MatriculaEstudiante m = obtenerAbierto(direccionId, id);
        m.setActivo(!Boolean.TRUE.equals(m.getActivo()));
        matriculaRepository.save(m);
    }

    public static String normalizarFiltroTipo(String tipo) {
        if (tipo == null || tipo.isBlank()) {
            return "";
        }
        return switch (tipo.trim().toUpperCase()) {
            case "PREMATRICULA" -> "PREMATRICULA";
            case "MATRICULA" -> "MATRICULA";
            case "BORRADOR" -> "BORRADOR";
            default -> "";
        };
    }

    private static boolean coincideFiltroTipo(MatriculaEstudiante m, String tipoNorm) {
        if (tipoNorm == null || tipoNorm.isEmpty()) {
            return true;
        }
        return switch (tipoNorm) {
            case "PREMATRICULA" -> m.esPrematriculaCompleta() || m.esBorradorPrematricula();
            case "MATRICULA" -> m.esBorradorMatricula();
            case "BORRADOR" -> m.esBorrador();
            default -> true;
        };
    }

    // ─── Internos ──────────────────────────────────────────────────────────────

    private Usuario finalizarMatricula(Direccion direccion, MatriculaEstudiante m, List<Long> documentoIdsFormulario) {
        hidratarPartesSiFaltan(m);
        boolean esRenovacion = m.getEstudiante() != null;
        Long excluirUsuarioId = esRenovacion ? m.getEstudiante().getId() : null;

        List<String> faltantes = calcularDatosFaltantes(direccion.getId(), m, documentoIdsFormulario);
        if (!faltantes.isEmpty()) {
            throw new IllegalArgumentException(
                    "Para completar la matrícula faltan: " + String.join(", ", faltantes) + ".");
        }

        validarPeriodoRenovacionDisponible(direccion.getId(), excluirUsuarioId, m.getAnioMatricula());
        if (m.getCedula() != null) {
            validarCedulaDisponible(direccion.getId(), m.getCedula(), m.getId(), excluirUsuarioId,
                    m.getAnioMatricula());
        }
        if (m.getEmail() != null) {
            validarEmailDisponible(direccion.getId(), m.getEmail(), m.getId(), excluirUsuarioId, m.getAnioMatricula());
        }
        validarUsuarioDisponible(direccion.getId(), m.getUsuario(), m.getId(), excluirUsuarioId, m.getAnioMatricula());

        Rol rolEstudiante = rolRepository.findByNombre(ROL_ESTUDIANTE)
                .orElseThrow(() -> new IllegalArgumentException("Rol de estudiante no configurado."));

        Usuario estudiante = esRenovacion ? m.getEstudiante() : new Usuario();
        estudiante.setPrimerNombre(m.getPrimerNombre());
        estudiante.setSegundoNombre(m.getSegundoNombre());
        estudiante.setPrimerApellido(m.getPrimerApellido());
        estudiante.setSegundoApellido(m.getSegundoApellido());
        estudiante.setNombre(PersonalService.construirNombreCompleto(
                m.getPrimerNombre(), m.getSegundoNombre(), m.getPrimerApellido(), m.getSegundoApellido()));
        estudiante.setCedula(m.getCedula());
        estudiante.setEmail(m.getEmail());
        estudiante.setUsuario(m.getUsuario());
        if (m.tienePassword()) {
            estudiante.setPassword(m.getPasswordHash());
        }
        estudiante.setNivelAcademico(m.getNivelAcademico());
        estudiante.setFechaNacimiento(m.getFechaNacimiento());
        estudiante.setGenero(m.getGenero());
        estudiante.setNacionalidad(m.getNacionalidad());
        estudiante.setTelefono(m.getTelefono());
        estudiante.setProvincia(m.getProvincia());
        estudiante.setCanton(m.getCanton());
        estudiante.setDistrito(m.getDistrito());
        estudiante.setDireccionExacta(m.getDireccionExacta());
        estudiante.setGradoIngreso(m.getGradoIngreso() != null
                ? m.getGradoIngreso()
                : (m.getNivelAcademico() != null ? m.getNivelAcademico().getGrado() : null));
        estudiante.setAproboPruebaEstandarizada(m.getAproboPruebaEstandarizada());
        estudiante.setEsPlanNacional(m.getEsPlanNacional());
        estudiante.setCentroProcedencia(m.getCentroProcedencia());
        estudiante.setAutorizaUsoImagen(m.getAutorizaUsoImagen());
        estudiante.setPoseeApoyoCurricular(m.getPoseeApoyoCurricular());
        estudiante.setBecado(m.getBecado());
        estudiante.setEnfermedad(m.getEnfermedad());
        estudiante.setMedicamentos(m.getMedicamentos());
        estudiante.setNumeroPoliza(m.getNumeroPoliza());
        estudiante.setPolizaRige(m.getPolizaRige());
        estudiante.setPolizaVence(m.getPolizaVence());
        estudiante.setActivo(Boolean.TRUE.equals(m.getActivo()));

        if (esRenovacion) {
            boolean tieneRolEstudiante = estudiante.getRoles().stream()
                    .anyMatch(r -> ROL_ESTUDIANTE.equals(r.getNombre()));
            if (!tieneRolEstudiante) {
                estudiante.getRoles().add(rolEstudiante);
            }
            boolean yaEnDireccion = estudiante.getDirecciones().stream()
                    .anyMatch(d -> d.getId().equals(direccion.getId()));
            if (!yaEnDireccion) {
                estudiante.getDirecciones().add(direccion);
            }
        } else {
            estudiante.setRoles(new HashSet<>(Set.of(rolEstudiante)));
            estudiante.setDirecciones(new HashSet<>(Set.of(direccion)));
        }

        estudiante.getMateriasEspeciales().removeIf(
                mat -> mat.getDireccion() != null && direccion.getId().equals(mat.getDireccion().getId()));
        for (Materia mat : m.getMateriasEspeciales()) {
            if (mat.getDireccion() != null && direccion.getId().equals(mat.getDireccion().getId())) {
                estudiante.getMateriasEspeciales().add(mat);
            }
        }

        Usuario guardado = usuarioRepository.save(estudiante);
        estudiantePeriodoService.asociar(direccion.getId(), guardado, m.getAnioMatricula());

        if (esRenovacion) {
            Set<Long> padresDeseadosIds = new HashSet<>();
            for (Usuario p : m.getPadres()) {
                padresDeseadosIds.add(p.getId());
            }
            List<Usuario> padresActuales = usuarioRepository.findPadresByEstudianteId(guardado.getId());
            for (Usuario padreActual : padresActuales) {
                if (!padresDeseadosIds.contains(padreActual.getId())) {
                    padreActual.getEstudiantes().removeIf(e -> e.getId().equals(guardado.getId()));
                    usuarioRepository.save(padreActual);
                }
            }
        }

        for (Usuario padre : m.getPadres()) {
            boolean yaEnDireccion = padre.getDirecciones().stream()
                    .anyMatch(d -> d.getId().equals(direccion.getId()));
            if (!yaEnDireccion) {
                padre.getDirecciones().add(direccion);
            }
            if (!usuarioRepository.existeVinculoPadreEstudiante(padre.getId(), guardado.getId())) {
                padre.getEstudiantes().add(guardado);
                usuarioRepository.save(padre);
            }
        }

        m.setEstudiante(guardado);
        m.setEstado(EstadoMatricula.COMPLETADA);
        m.setBorradorPrematricula(false);
        matriculaRepository.save(m);
        documentoEstudianteService.transferirDeMatriculaAEstudiante(direccion.getId(), m.getId(), guardado);

        log.info("Registro completado hacia Expedientes: matriculaId={}, estudianteId={}, nombre={}, renovacion={}",
                m.getId(), guardado.getId(), guardado.getNombre(), esRenovacion);
        return guardado;
    }

    private void sincronizarPadres(Direccion direccion, MatriculaEstudiante m, List<Long> padreIds) {
        if (padreIds == null) {
            return;
        }
        Set<Usuario> nuevos = new HashSet<>();
        for (Long padreId : padreIds) {
            if (padreId != null) {
                nuevos.add(obtenerPadreValido(direccion, padreId));
            }
        }
        m.setPadres(nuevos);
    }

    private void sincronizarMateriasEspeciales(Long direccionId, MatriculaEstudiante m, List<Long> materiaIds) {
        if (materiaIds == null) {
            return;
        }
        Set<Long> yaAsignadas = new HashSet<>();
        for (Materia actual : m.getMateriasEspeciales()) {
            if (actual.getId() != null) {
                yaAsignadas.add(actual.getId());
            }
        }
        Set<Materia> nuevas = new HashSet<>();
        for (Long materiaId : materiaIds) {
            if (materiaId != null) {
                nuevas.add(obtenerMateriaEspecialValida(direccionId, materiaId, yaAsignadas.contains(materiaId)));
            }
        }
        m.setMateriasEspeciales(nuevas);
    }

    private Materia obtenerMateriaEspecialValida(Long direccionId, Long materiaId, boolean permitirExistente) {
        Materia materia = materiaRepository.findByIdAndDireccionId(materiaId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Materia especial no encontrada."));
        if (!permitirExistente
                && (!Boolean.TRUE.equals(materia.getEspecial()) || !Boolean.TRUE.equals(materia.getActivo()))) {
            throw new IllegalArgumentException(
                    "La materia seleccionada no está disponible como materia especial activa.");
        }
        return materia;
    }

    private Usuario obtenerPadreValido(Direccion direccion, Long padreId) {
        Usuario padre = usuarioRepository.findById(padreId)
                .orElseThrow(() -> new IllegalArgumentException("Padre o encargado no encontrado."));
        if (padre.getRoles().stream().noneMatch(r -> "ROLE_PADRE".equals(r.getNombre()))) {
            throw new IllegalArgumentException("La persona indicada no tiene rol de padre o encargado.");
        }
        if (!mismaInstitucion(direccion, padre)) {
            throw new IllegalArgumentException("El encargado no pertenece a esta institución.");
        }
        boolean yaEnDireccion = padre.getDirecciones().stream()
                .anyMatch(d -> d.getId().equals(direccion.getId()));
        if (!yaEnDireccion) {
            padre.getDirecciones().add(direccion);
            usuarioRepository.save(padre);
        }
        return padre;
    }

    private void aplicarDatosFormulario(Long direccionId, MatriculaEstudiante m,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String cedula, String email, String usuario, String rawPassword, Long nivelId,
            Integer anioMatricula, boolean activo, DatosComplementariosEstudianteDTO datos) {
        String pNombre = validarParteNombre(primerNombre, true, "Primer nombre");
        String sNombre = validarParteNombre(segundoNombre, false, "Segundo nombre");
        String pApellido = validarParteNombre(primerApellido, true, "Primer apellido");
        String sApellido = validarParteNombre(segundoApellido, false, "Segundo apellido");
        String nombreCompleto = PersonalService.construirNombreCompleto(pNombre, sNombre, pApellido, sApellido);
        Integer anioValidado = validarAnio(anioMatricula);
        String cedulaLimpia = normalizarOpcional(cedula, 30, "La cédula no puede superar los 30 caracteres.");
        String emailLimpio = normalizarEmailOpcional(email);
        String usuarioLimpio = normalizarUsuarioOpcional(usuario);
        Long excluirUsuarioId = m.getEstudiante() != null ? m.getEstudiante().getId() : null;

        validarPeriodoRenovacionDisponible(direccionId, excluirUsuarioId, anioValidado);
        if (cedulaLimpia != null) {
            validarCedulaDisponible(direccionId, cedulaLimpia, m.getId(), excluirUsuarioId, anioValidado);
        }
        if (emailLimpio != null) {
            validarEmailDisponible(direccionId, emailLimpio, m.getId(), excluirUsuarioId, anioValidado);
        }
        if (usuarioLimpio != null) {
            validarUsuarioDisponible(direccionId, usuarioLimpio, m.getId(), excluirUsuarioId, anioValidado);
        }

        NivelAcademico nivel = null;
        if (nivelId != null) {
            nivel = nivelAcademicoRepository.findByIdAndDireccionId(nivelId, direccionId)
                    .orElseThrow(() -> new IllegalArgumentException("Sección no encontrada."));
        }

        m.setPrimerNombre(pNombre);
        m.setSegundoNombre(sNombre);
        m.setPrimerApellido(pApellido);
        m.setSegundoApellido(sApellido);
        m.setNombre(nombreCompleto);
        m.setCedula(cedulaLimpia);
        m.setEmail(emailLimpio);
        m.setUsuario(usuarioLimpio);
        m.setNivelAcademico(nivel);
        m.setAnioMatricula(anioValidado);
        m.setActivo(activo);
        if (rawPassword != null && !rawPassword.isBlank()) {
            m.setPasswordHash(passwordEncoder.encode(rawPassword));
        }
        if (datos != null) {
            aplicarDatosComplementarios(m, datos, nivel);
        } else if (nivel != null && m.getGradoIngreso() == null) {
            m.setGradoIngreso(nivel.getGrado());
        }
    }

    private void aplicarDatosComplementarios(MatriculaEstudiante m, DatosComplementariosEstudianteDTO d,
            NivelAcademico nivel) {
        Integer grado = d.getGradoIngreso();
        if (grado != null && (grado < 1 || grado > 12)) {
            throw new IllegalArgumentException("El nivel al que ingresará debe estar entre 1° y 12°.");
        }
        if (nivel != null) {
            if (grado != null && !grado.equals(nivel.getGrado())) {
                throw new IllegalArgumentException("La sección seleccionada no pertenece al nivel al que ingresará.");
            }
            if (grado == null) {
                grado = nivel.getGrado();
            }
        }
        validarRangoPoliza(d.getPolizaRige(), d.getPolizaVence());

        m.setFechaNacimiento(d.getFechaNacimiento());
        m.setGenero(normalizarOpcional(d.getGenero(), 30, "El género no puede superar los 30 caracteres."));
        m.setNacionalidad(
                normalizarOpcional(d.getNacionalidad(), 80, "La nacionalidad no puede superar los 80 caracteres."));
        m.setTelefono(normalizarOpcional(d.getTelefono(), 30, "El número celular no puede superar los 30 caracteres."));
        m.setProvincia(normalizarOpcional(d.getProvincia(), 60, "La provincia no puede superar los 60 caracteres."));
        m.setCanton(normalizarOpcional(d.getCanton(), 80, "El cantón no puede superar los 80 caracteres."));
        m.setDistrito(normalizarOpcional(d.getDistrito(), 80, "El distrito no puede superar los 80 caracteres."));
        m.setDireccionExacta(normalizarOpcional(d.getDireccionExacta(), 300,
                "La dirección exacta no puede superar los 300 caracteres."));
        m.setGradoIngreso(grado);
        m.setAproboPruebaEstandarizada(normalizarOpcional(d.getAproboPruebaEstandarizada(), 20,
                "El valor de prueba estandarizada no puede superar los 20 caracteres."));
        m.setEsPlanNacional(d.getEsPlanNacional());
        m.setCentroProcedencia(normalizarOpcional(d.getCentroProcedencia(), 150,
                "El centro educativo de procedencia no puede superar los 150 caracteres."));
        m.setAutorizaUsoImagen(d.getAutorizaUsoImagen());
        m.setPoseeApoyoCurricular(d.getPoseeApoyoCurricular());
        m.setBecado(d.getBecado());
        m.setEnfermedad(normalizarOpcional(d.getEnfermedad(), 300,
                "La descripción de enfermedad no puede superar los 300 caracteres."));
        m.setMedicamentos(
                normalizarOpcional(d.getMedicamentos(), 300, "Los medicamentos no pueden superar los 300 caracteres."));
        m.setNumeroPoliza(
                normalizarOpcional(d.getNumeroPoliza(), 60, "El número de póliza no puede superar los 60 caracteres."));
        m.setPolizaRige(d.getPolizaRige());
        m.setPolizaVence(d.getPolizaVence());
    }

    private static Integer parsearGradoOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        int grado;
        try {
            grado = Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El nivel seleccionado no es válido.");
        }
        if (grado < 1 || grado > 12) {
            throw new IllegalArgumentException("El nivel al que ingresará debe estar entre 1° y 12°.");
        }
        return grado;
    }

    private static LocalDate parsearFechaOpcional(String valor, String etiqueta) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(etiqueta + " no tiene un formato válido.");
        }
    }

    private static Boolean parsearBooleanoOpcional(String valor, String etiqueta) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        if ("true".equalsIgnoreCase(valor.trim())) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(valor.trim())) {
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException("El valor seleccionado para " + etiqueta + " no es válido.");
    }

    private static void validarRangoPoliza(LocalDate rige, LocalDate vence) {
        if (rige != null && vence != null && vence.isBefore(rige)) {
            throw new IllegalArgumentException(
                    "La fecha de vencimiento de la póliza no puede ser anterior a la fecha de inicio.");
        }
    }

    private static void hidratarPartesSiFaltan(MatriculaEstudiante m) {
        if (m.getPrimerNombre() == null && m.getNombre() != null && !m.getNombre().isBlank()) {
            String[] partes = PersonalService.descomponerNombre(m.getNombre());
            m.setPrimerNombre(partes[0]);
            m.setSegundoNombre(partes[1]);
            m.setPrimerApellido(partes[2]);
            m.setSegundoApellido(partes[3]);
        }
    }

    private static boolean mismaInstitucion(Direccion direccion, Usuario usuario) {
        if (direccion == null || usuario == null) {
            return false;
        }
        Long instId = direccion.getInstitucion() != null ? direccion.getInstitucion().getId() : null;
        return usuario.getDirecciones().stream().anyMatch(d -> d.getId().equals(direccion.getId())
                || (instId != null && d.getInstitucion() != null && instId.equals(d.getInstitucion().getId())));
    }

    private Direccion obtenerDireccion(Long direccionId) {
        return direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada."));
    }

    private String validarParteNombre(String valor, boolean obligatoria, String etiqueta) {
        if (valor == null || valor.isBlank()) {
            if (obligatoria) {
                throw new IllegalArgumentException("El campo " + etiqueta + " es obligatorio.");
            }
            return null;
        }
        String limpio = valor.trim();
        if (limpio.length() > 50) {
            throw new IllegalArgumentException("El campo " + etiqueta + " no puede superar los 50 caracteres.");
        }
        return limpio;
    }

    private Integer validarAnio(Integer anio) {
        if (anio == null) {
            throw new IllegalArgumentException("El período es obligatorio.");
        }
        if (anio < 1990 || anio > 2100) {
            throw new IllegalArgumentException("El período debe ser un año válido entre 1990 y 2100.");
        }
        return anio;
    }

    private String normalizarOpcional(String valor, int max, String msgLargo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.length() > max) {
            throw new IllegalArgumentException(msgLargo);
        }
        return limpio;
    }

    private String normalizarEmailOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String email = valor.trim().toLowerCase();
        if (!email.contains("@")) {
            throw new IllegalArgumentException("Ingresa un correo electrónico válido.");
        }
        if (email.length() > 150) {
            throw new IllegalArgumentException("El correo electrónico no puede superar los 150 caracteres.");
        }
        return email;
    }

    private String normalizarUsuarioOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String handle = valor.trim().toLowerCase();
        if (handle.length() > 60) {
            throw new IllegalArgumentException("El nombre de usuario no puede superar los 60 caracteres.");
        }
        return handle;
    }

    private Usuario obtenerEstudianteParaRenovar(Direccion direccion, Long estudianteId) {
        Usuario u = usuarioRepository.findById(estudianteId)
                .orElseThrow(() -> new IllegalArgumentException("Estudiante a renovar no encontrado."));
        boolean esEstudiante = u.getRoles().stream().anyMatch(r -> ROL_ESTUDIANTE.equals(r.getNombre()));
        if (!esEstudiante) {
            throw new IllegalArgumentException("La persona indicada no corresponde a un estudiante.");
        }
        Long instId = direccion.getInstitucion() != null ? direccion.getInstitucion().getId() : null;
        boolean pertenece = u.getDirecciones().stream().anyMatch(d -> d.getId().equals(direccion.getId())
                || (instId != null && d.getInstitucion() != null && instId.equals(d.getInstitucion().getId())));
        if (!pertenece) {
            throw new IllegalArgumentException("El estudiante indicado no pertenece a esta institución.");
        }
        return u;
    }

    private void validarPeriodoRenovacionDisponible(Long direccionId, Long estudianteId, Integer anioMatricula) {
        if (estudianteId == null || anioMatricula == null) {
            return;
        }
        if (matriculaRepository.existsByDireccionIdAndEstudianteIdAndAnioMatriculaAndEstado(
                direccionId, estudianteId, anioMatricula, EstadoMatricula.COMPLETADA)) {
            throw new IllegalArgumentException(
                    "Este estudiante ya tiene una matrícula completada para el período " + anioMatricula + ".");
        }
    }

    private void validarCedulaDisponible(Long direccionId, String cedula, Long excluirMatriculaId,
            Long excluirUsuarioId, Integer anioMatricula) {
        Optional<Usuario> existente = usuarioRepository.findByCedula(cedula)
                .filter(u -> excluirUsuarioId == null || !u.getId().equals(excluirUsuarioId));
        if (existente.isPresent()) {
            boolean esEst = existente.get().getRoles().stream().anyMatch(r -> ROL_ESTUDIANTE.equals(r.getNombre()));
            if (esEst) {
                throw new IllegalArgumentException(
                        "Ya existe un estudiante registrado con esa cédula. Usa «Consultar» para cargar sus datos y renovarlo.");
            }
            throw new IllegalArgumentException("Ya existe un usuario registrado con esa cédula.");
        }
        String compacta = limpiarSeparadores(normalizar(cedula));
        boolean duplicada = matriculaRepository.findAllByDireccionIdAndEstadoIn(direccionId, ESTADOS_ABIERTOS)
                .stream()
                .filter(otra -> excluirMatriculaId == null || !otra.getId().equals(excluirMatriculaId))
                .filter(otra -> anioMatricula == null || anioMatricula.equals(otra.getAnioMatricula()))
                .anyMatch(otra -> otra.getCedula() != null
                        && limpiarSeparadores(normalizar(otra.getCedula())).equals(compacta));
        if (duplicada) {
            throw new IllegalArgumentException(
                    "Ya existe una prematrícula o borrador registrado con esa cédula para el período " + anioMatricula
                            + ".");
        }
    }

    private void validarEmailDisponible(Long direccionId, String email, Long excluirMatriculaId,
            Long excluirUsuarioId, Integer anioMatricula) {
        boolean ocupadoEnUsuario = usuarioRepository.findByEmail(email)
                .filter(u -> excluirUsuarioId == null || !u.getId().equals(excluirUsuarioId))
                .isPresent();
        if (ocupadoEnUsuario) {
            throw new IllegalArgumentException("Ya existe una cuenta registrada con ese correo electrónico.");
        }
        boolean duplicado = matriculaRepository.findAllByDireccionIdAndEstadoIn(direccionId, ESTADOS_ABIERTOS)
                .stream()
                .filter(otra -> excluirMatriculaId == null || !otra.getId().equals(excluirMatriculaId))
                .filter(otra -> anioMatricula == null || anioMatricula.equals(otra.getAnioMatricula()))
                .anyMatch(otra -> email.equalsIgnoreCase(otra.getEmail()));
        if (duplicado) {
            throw new IllegalArgumentException(
                    "Ya existe una prematrícula o borrador con ese correo electrónico para el período " + anioMatricula
                            + ".");
        }
    }

    private void validarUsuarioDisponible(Long direccionId, String handle, Long excluirMatriculaId,
            Long excluirUsuarioId, Integer anioMatricula) {
        boolean ocupadoEnUsuario = usuarioRepository.findByUsuario(handle)
                .filter(u -> excluirUsuarioId == null || !u.getId().equals(excluirUsuarioId))
                .isPresent();
        if (ocupadoEnUsuario) {
            throw new IllegalArgumentException("Ese nombre de usuario ya está en uso.");
        }
        boolean duplicado = matriculaRepository.findAllByDireccionIdAndEstadoIn(direccionId, ESTADOS_ABIERTOS)
                .stream()
                .filter(otra -> excluirMatriculaId == null || !otra.getId().equals(excluirMatriculaId))
                .filter(otra -> anioMatricula == null || anioMatricula.equals(otra.getAnioMatricula()))
                .anyMatch(otra -> handle.equalsIgnoreCase(otra.getUsuario()));
        if (duplicado) {
            throw new IllegalArgumentException(
                    "Ese nombre de usuario ya está asignado a otra prematrícula o borrador para el período "
                            + anioMatricula + ".");
        }
    }

    private boolean coincideBusqueda(MatriculaEstudiante m, String f, String campo) {
        return switch (campo) {
            case "nombre" -> contieneNormalizado(m.getNombre(), f);
            case "email" -> contieneNormalizado(m.getEmail(), f);
            case "cedula" -> coincideCedula(m.getCedula(), f);
            case "seccion" -> coincideSeccion(m.getNivelAcademico(), f);
            case "periodo" -> m.getAnioMatricula() != null && String.valueOf(m.getAnioMatricula()).contains(f);
            case "tipo" -> coincideTipo(m, f);
            case "estado" -> coincideEstado(m.getActivo(), f, false);
            default -> contieneNormalizado(m.getNombre(), f)
                    || contieneNormalizado(m.getEmail(), f)
                    || coincideCedula(m.getCedula(), f)
                    || coincideSeccion(m.getNivelAcademico(), f)
                    || (m.getAnioMatricula() != null && String.valueOf(m.getAnioMatricula()).contains(f))
                    || coincideTipo(m, f)
                    || coincideEstado(m.getActivo(), f, true);
        };
    }

    private boolean coincideTipo(MatriculaEstudiante m, String f) {
        String base;
        if (m.esPrematriculaCompleta()) {
            base = "prematricula";
        } else if (m.esBorradorPrematricula()) {
            base = "prematricula borrador";
        } else {
            base = "matricula borrador";
        }
        String etiqueta = m.esRenovacion() ? base + " renovacion" : base;
        return etiqueta.contains(f);
    }

    private boolean contieneNormalizado(String valor, String f) {
        return valor != null && normalizar(valor).contains(f);
    }

    private boolean coincideCedula(String cedula, String f) {
        if (cedula == null) {
            return false;
        }
        if (normalizar(cedula).contains(f)) {
            return true;
        }
        String fCompacto = limpiarSeparadores(f);
        return !fCompacto.isEmpty() && limpiarSeparadores(normalizar(cedula)).contains(fCompacto);
    }

    private boolean coincideSeccion(NivelAcademico nivel, String f) {
        if (nivel == null) {
            return false;
        }
        String completo = normalizar(nivel.getNombreCompleto());
        if (completo.contains(f)) {
            return true;
        }
        String compacto = completo.replaceAll("\\s+", "");
        String fCompacto = f.replaceAll("\\s+", "");
        return !fCompacto.isEmpty() && compacto.contains(fCompacto);
    }

    private boolean coincideEstado(Boolean activo, String f, boolean modoTodas) {
        if (modoTodas && f.length() < 3) {
            return false;
        }
        String etiqueta = Boolean.TRUE.equals(activo) ? "activo" : "inactivo";
        return etiqueta.startsWith(f);
    }

    private static String limpiarSeparadores(String texto) {
        return texto.replaceAll("[\\s-]", "");
    }

    private static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase();
    }
}
