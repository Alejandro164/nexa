package com.chavescr.nexa.service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.DatosComplementariosEstudianteDTO;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.TelefonoUsuario;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DocenteBloqueoLeccionRepository;
import com.chavescr.nexa.repository.DocenteGuiaRepository;
import com.chavescr.nexa.repository.DocenteMateriaRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MateriaRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.RolRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional
public class PersonalService {

    private static final Logger log = LoggerFactory.getLogger(PersonalService.class);

    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final DireccionRepository direccionRepository;
    private final NivelAcademicoRepository nivelAcademicoRepository;
    private final DocenteMateriaRepository docenteMateriaRepository;
    private final DocenteGuiaRepository docenteGuiaRepository;
    private final DocenteBloqueoLeccionRepository docenteBloqueoLeccionRepository;
    private final PasswordEncoder passwordEncoder;
    private final EstudiantePeriodoService estudiantePeriodoService;
    private final MateriaRepository materiaRepository;

    public PersonalService(UsuarioRepository usuarioRepository,
                           RolRepository rolRepository,
                           DireccionRepository direccionRepository,
                           NivelAcademicoRepository nivelAcademicoRepository,
                           DocenteMateriaRepository docenteMateriaRepository,
                           DocenteGuiaRepository docenteGuiaRepository,
                           DocenteBloqueoLeccionRepository docenteBloqueoLeccionRepository,
                           PasswordEncoder passwordEncoder,
                           EstudiantePeriodoService estudiantePeriodoService,
                           MateriaRepository materiaRepository) {
        this.usuarioRepository = usuarioRepository;
        this.rolRepository = rolRepository;
        this.direccionRepository = direccionRepository;
        this.nivelAcademicoRepository = nivelAcademicoRepository;
        this.docenteMateriaRepository = docenteMateriaRepository;
        this.docenteGuiaRepository = docenteGuiaRepository;
        this.docenteBloqueoLeccionRepository = docenteBloqueoLeccionRepository;
        this.passwordEncoder = passwordEncoder;
        this.estudiantePeriodoService = estudiantePeriodoService;
        this.materiaRepository = materiaRepository;
    }

    @Transactional(readOnly = true)
    public List<Usuario> listarTodos(Long direccionId) {
        return usuarioRepository.findAllByDireccionId(direccionId);
    }

    @Transactional(readOnly = true)
    public List<Usuario> listarPorRol(Long direccionId, String rolNombre) {
        return usuarioRepository.findAllByDireccionIdAndRol(direccionId, rolNombre);
    }

    @Transactional(readOnly = true)
    public List<Usuario> listarPorRol(Long direccionId, String rolNombre, String filtro) {
        List<Usuario> todos = usuarioRepository.findAllByDireccionIdAndRol(direccionId, rolNombre);
        if (filtro == null || filtro.isBlank()) {
            return todos;
        }
        String f = normalizar(filtro.trim());
        return todos.stream()
                .filter(u -> normalizar(u.getNombre()).contains(f)
                        || (u.getCedula() != null && normalizar(u.getCedula()).contains(f)))
                .toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> listarEstudiantes(Long direccionId, String filtro, String campo, Integer periodo) {
        List<Usuario> todos = usuarioRepository.findAllByDireccionIdAndRol(direccionId, "ROLE_ESTUDIANTE");
        String campoNormalizado = normalizarCampoEstudiante(campo);
        String f = filtro == null || filtro.isBlank() ? null : normalizar(filtro.trim());
        Map<Long, List<Integer>> anios = estudiantePeriodoService.aniosPorEstudiante(direccionId);

        return todos.stream()
                .filter(u -> periodo == null || anios.getOrDefault(u.getId(), List.of()).contains(periodo))
                .filter(u -> f == null || coincideBusquedaEstudiante(u, f, campoNormalizado,
                        anios.getOrDefault(u.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Integer> listarPeriodosEstudiantes(Long direccionId) {
        return estudiantePeriodoService.listarAniosConfigurados(direccionId);
    }

    public static String[] descomponerNombre(String nombreCompleto) {
        if (nombreCompleto == null || nombreCompleto.isBlank()) {
            return new String[] { "", null, "", null };
        }
        String[] tokens = nombreCompleto.trim().split("\\s+");
        if (tokens.length == 1) {
            return new String[] { truncar(tokens[0], 50), null, null, null };
        }
        if (tokens.length == 2) {
            return new String[] { truncar(tokens[0], 50), null, truncar(tokens[1], 50), null };
        }
        if (tokens.length == 3) {
            return new String[] { truncar(tokens[0], 50), null, truncar(tokens[1], 50), truncar(tokens[2], 50) };
        }
        StringBuilder segundoNombre = new StringBuilder();
        for (int i = 1; i < tokens.length - 2; i++) {
            if (i > 1) segundoNombre.append(' ');
            segundoNombre.append(tokens[i]);
        }
        return new String[] {
                truncar(tokens[0], 50),
                truncar(segundoNombre.toString(), 50),
                truncar(tokens[tokens.length - 2], 50),
                truncar(tokens[tokens.length - 1], 50)
        };
    }

    public static String construirNombreCompleto(String primerNombre, String segundoNombre,
            String primerApellido, String segundoApellido) {
        StringBuilder sb = new StringBuilder();
        for (String parte : new String[] { primerNombre, segundoNombre, primerApellido, segundoApellido }) {
            if (parte != null && !parte.isBlank()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(parte.trim());
            }
        }
        String completo = sb.toString().trim();
        if (completo.isEmpty()) {
            throw new IllegalArgumentException("El primer nombre y el primer apellido son obligatorios.");
        }
        if (completo.length() > 100) {
            throw new IllegalArgumentException("El nombre completo no puede superar los 100 caracteres.");
        }
        return completo;
    }

    private static String truncar(String valor, int max) {
        if (valor == null) return null;
        return valor.length() > max ? valor.substring(0, max) : valor;
    }

    private static String limpiarParteNombre(String valor, boolean obligatoria, String etiqueta) {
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

    public static String normalizarCampoEstudiante(String campo) {
        if (campo == null || campo.isBlank()) {
            return "todas";
        }
        return switch (campo.trim().toLowerCase()) {
            case "nombre", "email", "cedula", "seccion", "periodo", "estado", "tipo" -> campo.trim().toLowerCase();
            default -> "todas";
        };
    }

    private boolean coincideBusquedaEstudiante(Usuario u, String f, String campo, List<Integer> anios) {
        return switch (campo) {
            case "nombre" -> contieneNormalizado(u.getNombre(), f);
            case "email" -> contieneNormalizado(u.getEmail(), f);
            case "cedula" -> coincideCedula(u.getCedula(), f);
            case "seccion" -> coincideSeccion(u.getNivelAcademico(), f);
            case "periodo" -> contieneAnio(anios, f);
            case "estado" -> coincideEstado(u.getActivo(), f, false);
            default -> contieneNormalizado(u.getNombre(), f)
                    || contieneNormalizado(u.getEmail(), f)
                    || coincideCedula(u.getCedula(), f)
                    || coincideSeccion(u.getNivelAcademico(), f)
                    || contieneAnio(anios, f)
                    || coincideEstado(u.getActivo(), f, true);
        };
    }

    private static boolean contieneAnio(List<Integer> anios, String filtro) {
        if (anios == null) {
            return false;
        }
        for (Integer anio : anios) {
            if (anio != null && String.valueOf(anio).contains(filtro)) {
                return true;
            }
        }
        return false;
    }

    private boolean contieneNormalizado(String valor, String filtroNormalizado) {
        return valor != null && normalizar(valor).contains(filtroNormalizado);
    }

    private boolean coincideCedula(String cedula, String filtroNormalizado) {
        if (cedula == null) {
            return false;
        }
        if (normalizar(cedula).contains(filtroNormalizado)) {
            return true;
        }
        String filtroSinSeparadores = filtroNormalizado.replaceAll("[\\s-]", "");
        if (filtroSinSeparadores.isEmpty()) {
            return false;
        }
        String cedulaSinSeparadores = normalizar(cedula).replaceAll("[\\s-]", "");
        return cedulaSinSeparadores.contains(filtroSinSeparadores);
    }

    private boolean coincideSeccion(NivelAcademico nivel, String filtroNormalizado) {
        if (nivel == null) {
            return false;
        }
        String completo = normalizar(nivel.getNombreCompleto());
        if (completo.contains(filtroNormalizado)) {
            return true;
        }
        String compacto = completo.replaceAll("\\s+", "");
        String filtroCompacto = filtroNormalizado.replaceAll("\\s+", "");
        return !filtroCompacto.isEmpty() && compacto.contains(filtroCompacto);
    }

    private boolean coincideEstado(Boolean activo, String filtroNormalizado, boolean modoTodas) {
        if (modoTodas && filtroNormalizado.length() < 3) {
            return false;
        }
        String etiqueta = Boolean.TRUE.equals(activo) ? "activo" : "inactivo";
        return etiqueta.startsWith(filtroNormalizado);
    }

    private String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase();
    }

    private static String compactarCedula(String cedula) {
        if (cedula == null) {
            return "";
        }
        return Normalizer.normalize(cedula, Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase()
                .replaceAll("[\\s-]", "");
    }

    private boolean perteneceAInstitucion(Long direccionId, Usuario usuario) {
        Direccion actual = direccionRepository.findById(direccionId).orElse(null);
        if (actual == null || usuario == null) {
            return false;
        }
        Long instId = actual.getInstitucion() != null ? actual.getInstitucion().getId() : null;
        return usuario.getDirecciones().stream().anyMatch(d -> d.getId().equals(direccionId)
                || (instId != null && d.getInstitucion() != null && instId.equals(d.getInstitucion().getId())));
    }

    @Transactional(readOnly = true)
    public List<Rol> listarRoles() {
        return rolRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Rol obtenerRolPorNombre(String nombre) {
        return rolRepository.findByNombre(nombre)
                .orElseThrow(() -> new IllegalArgumentException("Rol no encontrado: " + nombre));
    }

    @Transactional(readOnly = true)
    public Usuario obtenerPorId(Long direccionId, Long id) {
        return usuarioRepository.findById(id)
                .filter(u -> u.getDirecciones().stream().anyMatch(i -> i.getId().equals(direccionId)))
                .orElseThrow(() -> new IllegalArgumentException("Funcionario no encontrado"));
    }

    public Usuario guardar(Long direccionId, Long id, String nombre, String email,
                           String usuario, String cedula, String rawPassword,
                           boolean activo, List<Long> rolIds) {
        return guardar(direccionId, id, nombre, email, usuario, cedula, rawPassword, activo, rolIds, null);
    }

    public Usuario guardar(Long direccionId, Long id, String nombre, String email,
                           String usuario, String cedula, String rawPassword,
                           boolean activo, List<Long> rolIds, Long nivelId) {
        return guardar(direccionId, id, nombre, email, usuario, cedula, rawPassword, activo, rolIds, nivelId, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario guardar(Long direccionId, Long id, String nombre, String email,
                           String usuario, String cedula, String rawPassword,
                           boolean activo, List<Long> rolIds, Long nivelId, Integer anioMatricula) {
        if (direccionId == null) {
            throw new IllegalArgumentException("Seleccione una dirección antes de registrar personas.");
        }
        Direccion inst = direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));

        String cedulaNormalizada = cedula != null && !cedula.isBlank() ? cedula.trim() : null;
        String emailNormalizado = email != null && !email.isBlank() ? email.trim().toLowerCase() : null;
        if (emailNormalizado != null && !emailNormalizado.contains("@")) {
            throw new IllegalArgumentException("Ingresa un correo electrónico válido.");
        }
        String usuarioNormalizado = usuario.trim().toLowerCase();

        Usuario u = resolverPersona(direccionId, id, cedulaNormalizada, emailNormalizado, usuarioNormalizado);
        boolean nuevo = u.getId() == null;
        if (!nuevo && id == null && u.getRoles().stream().anyMatch(r -> "ROLE_ESTUDIANTE".equals(r.getNombre()))
                && u.getDirecciones().stream().anyMatch(otra -> !otra.getId().equals(direccionId))) {
            throw new IllegalArgumentException("Este estudiante ya pertenece a otra dirección.");
        }
        if (!nuevo && id == null && u.getRoles().stream().noneMatch(r -> "ROLE_ESTUDIANTE".equals(r.getNombre()))
                && rolIds != null && rolIds.stream().anyMatch(rid -> {
                    Rol rol = rolRepository.findById(rid).orElse(null);
                    return rol != null && "ROLE_ESTUDIANTE".equals(rol.getNombre());
                })) {
            throw new IllegalArgumentException("Ya existe una persona con esa cédula. No se crea otro estudiante.");
        }

        if (nuevo && (rawPassword == null || rawPassword.isBlank())) {
            throw new IllegalArgumentException("La contraseña es obligatoria al crear una persona");
        }

        u.setNombre(nombre.trim());
        u.setEmail(emailNormalizado);
        u.setUsuario(usuarioNormalizado);
        u.setCedula(cedulaNormalizada);
        u.setActivo(activo);

        if (rawPassword != null && !rawPassword.isBlank()) {
            u.setPassword(passwordEncoder.encode(rawPassword));
        }

        Set<Rol> roles = rolIds == null ? Set.of() :
                rolIds.stream()
                      .map(rid -> rolRepository.findById(rid)
                              .orElseThrow(() -> new IllegalArgumentException("Rol no encontrado: " + rid)))
                      .collect(Collectors.toSet());
        if (id == null && !nuevo) {
            u.getRoles().addAll(roles);
            roles = u.getRoles();
        } else {
            u.setRoles(roles);
        }

        if (esEstudiante(roles)) {
            if (u.getDirecciones().stream().anyMatch(otra -> !otra.getId().equals(direccionId))) {
                throw new IllegalArgumentException("Este estudiante ya pertenece a otra dirección.");
            }
            u.setDirecciones(new java.util.HashSet<>(Set.of(inst)));
        } else {
            if (u.getDirecciones() == null) {
                u.setDirecciones(new java.util.HashSet<>());
            }
            u.getDirecciones().add(inst);
        }

        if (nivelId != null) {
            NivelAcademico nivel = nivelAcademicoRepository.findByIdAndDireccionId(nivelId, direccionId)
                    .orElseThrow(() -> new IllegalArgumentException("Sección no encontrada"));
            u.setNivelAcademico(nivel);
        } else if (esEstudiante(roles)) {
            u.setNivelAcademico(null);
        }

        Usuario guardado = usuarioRepository.save(u);
        if (esEstudiante(roles)) {
            boolean alta = id == null;
            if (anioMatricula != null) {
                if (alta) {
                    estudiantePeriodoService.asociar(direccionId, guardado, anioMatricula);
                } else {
                    estudiantePeriodoService.reemplazarVisible(direccionId, guardado, anioMatricula);
                }
            } else if (alta || estudiantePeriodoService.aniosDe(direccionId, guardado.getId()).isEmpty()) {
                estudiantePeriodoService.asociar(direccionId, guardado, null);
            }
        }
        log.info("Personal guardado: id={}, nombre={}", guardado.getId(), guardado.getNombre());
        return guardado;
    }

    public void eliminar(Long direccionId, Long id) {
        Usuario u = obtenerPorId(direccionId, id);
        docenteMateriaRepository.deleteByDocenteId(id);
        docenteGuiaRepository.deleteByDocenteId(id);
        docenteBloqueoLeccionRepository.deleteByDocenteId(id);
        usuarioRepository.delete(u);
        log.info("Personal eliminado: id={}", id);
    }

    public void toggleActivo(Long direccionId, Long id) {
        Usuario u = obtenerPorId(direccionId, id);
        u.setActivo(!u.getActivo());
        usuarioRepository.save(u);
    }

    @Transactional(rollbackFor = Exception.class)
    public void desactivar(Long direccionId, Long id) {
        Usuario u = obtenerPorId(direccionId, id);
        if (Boolean.TRUE.equals(u.getActivo())) {
            u.setActivo(false);
            usuarioRepository.save(u);
            log.info("Estudiante desactivado (soft delete): id={}", id);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario guardarEstudiante(Long direccionId, Long id,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String email, String usuario, String cedula, String rawPassword,
            boolean activo, Long nivelId, Integer anioMatricula) {
        return guardarEstudiante(direccionId, id, primerNombre, segundoNombre, primerApellido, segundoApellido,
                email, usuario, cedula, rawPassword, activo, nivelId, anioMatricula, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario guardarEstudiante(Long direccionId, Long id,
            String primerNombre, String segundoNombre, String primerApellido, String segundoApellido,
            String email, String usuario, String cedula, String rawPassword,
            boolean activo, Long nivelId, Integer anioMatricula,
            DatosComplementariosEstudianteDTO datos) {
        String pNombre = limpiarParteNombre(primerNombre, true, "Primer nombre");
        String sNombre = limpiarParteNombre(segundoNombre, false, "Segundo nombre");
        String pApellido = limpiarParteNombre(primerApellido, true, "Primer apellido");
        String sApellido = limpiarParteNombre(segundoApellido, false, "Segundo apellido");
        String nombreCompleto = construirNombreCompleto(pNombre, sNombre, pApellido, sApellido);

        List<Long> rolIds = List.of(obtenerRolPorNombre("ROLE_ESTUDIANTE").getId());
        Usuario guardado = guardar(direccionId, id, nombreCompleto, email, usuario, cedula,
                rawPassword, activo, rolIds, nivelId, anioMatricula);
        guardado.setPrimerNombre(pNombre);
        guardado.setSegundoNombre(sNombre);
        guardado.setPrimerApellido(pApellido);
        guardado.setSegundoApellido(sApellido);
        if (datos != null) {
            aplicarDatosComplementariosEstudiante(guardado, datos);
        } else if (guardado.getNivelAcademico() != null && guardado.getGradoIngreso() == null) {
            guardado.setGradoIngreso(guardado.getNivelAcademico().getGrado());
        }
        return usuarioRepository.save(guardado);
    }

    private void aplicarDatosComplementariosEstudiante(Usuario u, DatosComplementariosEstudianteDTO d) {
        Integer grado = d.getGradoIngreso();
        if (grado != null && (grado < 1 || grado > 12)) {
            throw new IllegalArgumentException("El nivel al que ingresará debe estar entre 1° y 12°.");
        }
        if (u.getNivelAcademico() != null) {
            if (grado != null && !grado.equals(u.getNivelAcademico().getGrado())) {
                throw new IllegalArgumentException("La sección seleccionada no pertenece al nivel al que ingresará.");
            }
            if (grado == null) {
                grado = u.getNivelAcademico().getGrado();
            }
        }
        validarRangoPolizaEstudiante(d.getPolizaRige(), d.getPolizaVence());

        u.setFechaNacimiento(d.getFechaNacimiento());
        u.setGenero(normalizarTextoOpcional(d.getGenero(), 30, "El género no puede superar los 30 caracteres."));
        u.setNacionalidad(normalizarTextoOpcional(d.getNacionalidad(), 80, "La nacionalidad no puede superar los 80 caracteres."));
        u.setTelefono(normalizarTextoOpcional(d.getTelefono(), 30, "El número celular no puede superar los 30 caracteres."));
        u.setProvincia(normalizarTextoOpcional(d.getProvincia(), 60, "La provincia no puede superar los 60 caracteres."));
        u.setCanton(normalizarTextoOpcional(d.getCanton(), 80, "El cantón no puede superar los 80 caracteres."));
        u.setDistrito(normalizarTextoOpcional(d.getDistrito(), 80, "El distrito no puede superar los 80 caracteres."));
        u.setDireccionExacta(normalizarTextoOpcional(d.getDireccionExacta(), 300, "La dirección exacta no puede superar los 300 caracteres."));
        u.setGradoIngreso(grado);
        u.setAproboPruebaEstandarizada(normalizarTextoOpcional(d.getAproboPruebaEstandarizada(), 20,
                "El valor de prueba estandarizada no puede superar los 20 caracteres."));
        u.setEsPlanNacional(d.getEsPlanNacional());
        u.setCentroProcedencia(normalizarTextoOpcional(d.getCentroProcedencia(), 150,
                "El centro educativo de procedencia no puede superar los 150 caracteres."));
        u.setAutorizaUsoImagen(d.getAutorizaUsoImagen());
        u.setPoseeApoyoCurricular(d.getPoseeApoyoCurricular());
        u.setBecado(d.getBecado());
        u.setEnfermedad(normalizarTextoOpcional(d.getEnfermedad(), 300, "La descripción de enfermedad no puede superar los 300 caracteres."));
        u.setMedicamentos(normalizarTextoOpcional(d.getMedicamentos(), 300, "Los medicamentos no pueden superar los 300 caracteres."));
        u.setNumeroPoliza(normalizarTextoOpcional(d.getNumeroPoliza(), 60, "El número de póliza no puede superar los 60 caracteres."));
        u.setPolizaRige(d.getPolizaRige());
        u.setPolizaVence(d.getPolizaVence());
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario actualizarCampoEstudiante(Long direccionId, Long id, String campo, String valor) {
        Usuario u = obtenerPorId(direccionId, id);
        if (!esEstudiante(u.getRoles())) {
            throw new IllegalArgumentException("Estudiante no encontrado.");
        }
        String clave = campo == null ? "" : campo.trim();
        switch (clave) {
            case "primerNombre", "segundoNombre", "primerApellido", "segundoApellido" -> {
                if (u.getPrimerNombre() == null && u.getNombre() != null && !u.getNombre().isBlank()) {
                    String[] partes = descomponerNombre(u.getNombre());
                    u.setPrimerNombre(partes[0]);
                    u.setSegundoNombre(partes[1]);
                    u.setPrimerApellido(partes[2]);
                    u.setSegundoApellido(partes[3]);
                }
                switch (clave) {
                    case "primerNombre" -> u.setPrimerNombre(limpiarParteNombre(valor, true, "Primer nombre"));
                    case "segundoNombre" -> u.setSegundoNombre(limpiarParteNombre(valor, false, "Segundo nombre"));
                    case "primerApellido" -> u.setPrimerApellido(limpiarParteNombre(valor, true, "Primer apellido"));
                    case "segundoApellido" -> u.setSegundoApellido(limpiarParteNombre(valor, false, "Segundo apellido"));
                }
                u.setNombre(construirNombreCompleto(
                        u.getPrimerNombre(), u.getSegundoNombre(), u.getPrimerApellido(), u.getSegundoApellido()));
            }
            case "nombre" -> {
                String limpio = valor == null ? "" : valor.trim();
                if (limpio.isEmpty()) {
                    throw new IllegalArgumentException("El nombre completo es obligatorio.");
                }
                if (limpio.length() > 100) {
                    throw new IllegalArgumentException("El nombre completo no puede superar los 100 caracteres.");
                }
                u.setNombre(limpio);
                String[] partes = descomponerNombre(limpio);
                u.setPrimerNombre(partes[0]);
                u.setSegundoNombre(partes[1]);
                u.setPrimerApellido(partes[2]);
                u.setSegundoApellido(partes[3]);
            }
            case "cedula" -> {
                String cedula = valor == null || valor.isBlank() ? null : valor.trim();
                if (cedula != null && cedula.length() > 30) {
                    throw new IllegalArgumentException("La cédula no puede superar los 30 caracteres.");
                }
                if (cedula != null && usuarioRepository.findByCedula(cedula)
                        .filter(otro -> !otro.getId().equals(id))
                        .isPresent()) {
                    throw new IllegalArgumentException("Ya existe otra persona registrada con esa cédula.");
                }
                u.setCedula(cedula);
            }
            case "email" -> {
                String email = valor == null || valor.isBlank() ? null : valor.trim().toLowerCase();
                if (email != null) {
                    if (!email.contains("@")) {
                        throw new IllegalArgumentException("Ingresa un correo electrónico válido.");
                    }
                    if (email.length() > 150) {
                        throw new IllegalArgumentException("El correo electrónico no puede superar los 150 caracteres.");
                    }
                    if (usuarioRepository.findByEmail(email)
                            .filter(otro -> !otro.getId().equals(id))
                            .isPresent()) {
                        throw new IllegalArgumentException("Ya existe otra persona registrada con ese correo electrónico.");
                    }
                }
                u.setEmail(email);
            }
            case "usuario" -> {
                String handle = valor == null ? "" : valor.trim().toLowerCase();
                if (handle.isEmpty()) {
                    throw new IllegalArgumentException("El nombre de usuario es obligatorio.");
                }
                if (handle.length() > 60) {
                    throw new IllegalArgumentException("El nombre de usuario no puede superar los 60 caracteres.");
                }
                if (usuarioRepository.findByUsuario(handle)
                        .filter(otro -> !otro.getId().equals(id))
                        .isPresent()) {
                    throw new IllegalArgumentException("Ese nombre de usuario ya está en uso.");
                }
                u.setUsuario(handle);
            }
            case "nivelId" -> {
                if (valor == null || valor.isBlank()) {
                    throw new IllegalArgumentException("Debes seleccionar una sección.");
                }
                Long nivelId;
                try {
                    nivelId = Long.valueOf(valor.trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("La sección seleccionada no es válida.");
                }
                NivelAcademico nivel = nivelAcademicoRepository.findByIdAndDireccionId(nivelId, direccionId)
                        .orElseThrow(() -> new IllegalArgumentException("Sección no encontrada."));
                u.setNivelAcademico(nivel);
                u.setGradoIngreso(nivel.getGrado());
            }
            case "gradoIngreso" -> {
                Integer grado = parsearGradoOpcionalEstudiante(valor);
                if (grado == null && u.getNivelAcademico() != null) {
                    throw new IllegalArgumentException(
                            "No puedes quitar el nivel mientras la sección siga asignada. Cambia la sección o elige otro nivel.");
                }
                if (grado != null && u.getNivelAcademico() != null
                        && !grado.equals(u.getNivelAcademico().getGrado())) {
                    boolean haySeccion = nivelAcademicoRepository
                            .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId)
                            .stream()
                            .anyMatch(n -> grado.equals(n.getGrado()));
                    if (!haySeccion) {
                        throw new IllegalArgumentException(
                                "No hay secciones activas para " + grado
                                        + "° en esta sede. Elige otro nivel o crea la sección en Configuración académica.");
                    }
                    u.setNivelAcademico(null);
                }
                u.setGradoIngreso(grado);
            }
            case "fechaNacimiento" -> u.setFechaNacimiento(parsearFechaOpcionalEstudiante(valor, "La fecha de nacimiento"));
            case "genero" -> u.setGenero(normalizarTextoOpcional(valor, 30, "El género no puede superar los 30 caracteres."));
            case "nacionalidad" -> u.setNacionalidad(normalizarTextoOpcional(valor, 80, "La nacionalidad no puede superar los 80 caracteres."));
            case "telefono" -> u.setTelefono(normalizarTextoOpcional(valor, 30, "El número celular no puede superar los 30 caracteres."));
            case "provincia" -> {
                String nueva = normalizarTextoOpcional(valor, 60, "La provincia no puede superar los 60 caracteres.");
                if (!Objects.equals(nueva, u.getProvincia())) {
                    u.setProvincia(nueva);
                    u.setCanton(null);
                    u.setDistrito(null);
                }
            }
            case "canton" -> {
                String nuevo = normalizarTextoOpcional(valor, 80, "El cantón no puede superar los 80 caracteres.");
                if (nuevo != null && (u.getProvincia() == null || u.getProvincia().isBlank())) {
                    throw new IllegalArgumentException("Define primero la provincia antes de elegir el cantón.");
                }
                if (!Objects.equals(nuevo, u.getCanton())) {
                    u.setCanton(nuevo);
                    u.setDistrito(null);
                }
            }
            case "distrito" -> {
                String nuevo = normalizarTextoOpcional(valor, 80, "El distrito no puede superar los 80 caracteres.");
                if (nuevo != null && (u.getCanton() == null || u.getCanton().isBlank())) {
                    throw new IllegalArgumentException("Define primero el cantón antes de elegir el distrito.");
                }
                u.setDistrito(nuevo);
            }
            case "direccionExacta" -> u.setDireccionExacta(normalizarTextoOpcional(valor, 300, "La dirección exacta no puede superar los 300 caracteres."));
            case "aproboPruebaEstandarizada" -> u.setAproboPruebaEstandarizada(
                    normalizarTextoOpcional(valor, 20, "El valor de prueba estandarizada no puede superar los 20 caracteres."));
            case "esPlanNacional" -> u.setEsPlanNacional(parsearBooleanoOpcionalEstudiante(valor, "¿Es plan nacional?"));
            case "centroProcedencia" -> u.setCentroProcedencia(
                    normalizarTextoOpcional(valor, 150, "El centro educativo de procedencia no puede superar los 150 caracteres."));
            case "autorizaUsoImagen" -> u.setAutorizaUsoImagen(parsearBooleanoOpcionalEstudiante(valor, "Autorizo el uso de imagen"));
            case "poseeApoyoCurricular" -> u.setPoseeApoyoCurricular(parsearBooleanoOpcionalEstudiante(valor, "Posee apoyo curricular"));
            case "becado" -> u.setBecado(parsearBooleanoOpcionalEstudiante(valor, "Becado"));
            case "enfermedad" -> u.setEnfermedad(normalizarTextoOpcional(valor, 300, "La descripción de enfermedad no puede superar los 300 caracteres."));
            case "medicamentos" -> u.setMedicamentos(normalizarTextoOpcional(valor, 300, "Los medicamentos no pueden superar los 300 caracteres."));
            case "numeroPoliza" -> u.setNumeroPoliza(normalizarTextoOpcional(valor, 60, "El número de póliza no puede superar los 60 caracteres."));
            case "polizaRige" -> {
                LocalDate rige = parsearFechaOpcionalEstudiante(valor, "La fecha de inicio de póliza");
                validarRangoPolizaEstudiante(rige, u.getPolizaVence());
                u.setPolizaRige(rige);
            }
            case "polizaVence" -> {
                LocalDate vence = parsearFechaOpcionalEstudiante(valor, "La fecha de vencimiento de póliza");
                validarRangoPolizaEstudiante(u.getPolizaRige(), vence);
                u.setPolizaVence(vence);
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
                estudiantePeriodoService.reemplazarVisible(direccionId, u, anio);
            }
            case "activo" -> {
                if (valor == null || (!"true".equalsIgnoreCase(valor.trim()) && !"false".equalsIgnoreCase(valor.trim()))) {
                    throw new IllegalArgumentException("El estado seleccionado no es válido.");
                }
                u.setActivo(Boolean.parseBoolean(valor.trim()));
            }
            case "password" -> {
                if (valor == null || valor.isBlank()) {
                    throw new IllegalArgumentException("La nueva contraseña no puede estar vacía.");
                }
                u.setPassword(passwordEncoder.encode(valor));
            }
            default -> throw new IllegalArgumentException("El campo seleccionado no se puede editar.");
        }
        Usuario guardado = usuarioRepository.save(u);
        log.info("Campo '{}' actualizado para estudiante id={}", clave, id);
        return guardado;
    }

    private static String normalizarTextoOpcional(String valor, int max, String msgLargo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.length() > max) {
            throw new IllegalArgumentException(msgLargo);
        }
        return limpio;
    }

    private static Integer parsearGradoOpcionalEstudiante(String valor) {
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

    private static LocalDate parsearFechaOpcionalEstudiante(String valor, String etiqueta) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(etiqueta + " no tiene un formato válido.");
        }
    }

    private static Boolean parsearBooleanoOpcionalEstudiante(String valor, String etiqueta) {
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

    private static void validarRangoPolizaEstudiante(LocalDate rige, LocalDate vence) {
        if (rige != null && vence != null && vence.isBefore(rige)) {
            throw new IllegalArgumentException("La fecha de vencimiento de la póliza no puede ser anterior a la fecha de inicio.");
        }
    }

    // ─── VÍNCULO PADRE-ESTUDIANTE ────────────────────────────────
    // La relación es dueña del lado padre.estudiantes (@JoinTable en esa dirección) — vincular y
    // desvincular siempre mutan y guardan al padre, nunca al estudiante directamente.

    @Transactional(readOnly = true)
    public Optional<Usuario> buscarPadrePorCedula(Long direccionId, String cedula) {
        if (direccionId == null || cedula == null || cedula.isBlank()) {
            return Optional.empty();
        }
        String buscada = compactarCedula(cedula);
        if (buscada.isEmpty()) {
            return Optional.empty();
        }
        Direccion direccion = direccionRepository.findById(direccionId).orElse(null);
        if (direccion == null || direccion.getInstitucion() == null) {
            return Optional.empty();
        }
        return usuarioRepository.findPadresPorInstitucion(direccion.getInstitucion().getId()).stream()
                .filter(u -> u.getCedula() != null && compactarCedula(u.getCedula()).equals(buscada))
                .findFirst();
    }

    @Transactional(readOnly = true)
    public Optional<Usuario> obtenerEncargadoDeInstitucion(Long direccionId, Long padreId) {
        if (direccionId == null || padreId == null) {
            return Optional.empty();
        }
        return usuarioRepository.findById(padreId)
                .filter(u -> u.getRoles().stream().anyMatch(r -> "ROLE_PADRE".equals(r.getNombre())))
                .filter(u -> perteneceAInstitucion(direccionId, u));
    }

    public void vincularPadre(Long direccionId, Long estudianteId, Long padreId) {
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        Usuario padre = usuarioRepository.findById(padreId)
                .orElseThrow(() -> new IllegalArgumentException("Padre no encontrado"));
        if (padre.getRoles().stream().noneMatch(r -> "ROLE_PADRE".equals(r.getNombre()))) {
            throw new IllegalArgumentException("La persona indicada no es un padre.");
        }
        if (!perteneceAInstitucion(direccionId, padre)) {
            throw new IllegalArgumentException("El encargado no pertenece a esta institución.");
        }
        boolean yaEsta = padre.getDirecciones().stream().anyMatch(i -> i.getId().equals(direccionId));
        if (!yaEsta) {
            Direccion inst = direccionRepository.findById(direccionId)
                    .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
            padre.getDirecciones().add(inst);
        }
        if (!usuarioRepository.existeVinculoPadreEstudiante(padre.getId(), estudiante.getId())) {
            padre.getEstudiantes().add(estudiante);
            usuarioRepository.save(padre);
            log.info("Vínculo padre-estudiante creado: padre={}, estudiante={}", padre.getId(), estudiante.getId());
        }
    }

    public void desvincularPadre(Long direccionId, Long estudianteId, Long padreId) {
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        Usuario padre = obtenerPorId(direccionId, padreId);
        padre.getEstudiantes().remove(estudiante);
        usuarioRepository.save(padre);
        log.info("Vínculo padre-estudiante eliminado: padre={}, estudiante={}", padre.getId(), estudiante.getId());
    }

    @Transactional(readOnly = true)
    public List<Usuario> listarPadresDe(Long direccionId, Long estudianteId) {
        obtenerPorId(direccionId, estudianteId);
        return usuarioRepository.findPadresByEstudianteId(estudianteId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario guardarTelefonosPadre(Long direccionId, Long padreId,
            List<String> numeros, List<String> etiquetas) {
        Usuario padre = obtenerPorId(direccionId, padreId);
        if (padre.getRoles().stream().noneMatch(r -> "ROLE_PADRE".equals(r.getNombre()))) {
            throw new IllegalArgumentException("La persona indicada no es un padre o encargado.");
        }
        aplicarTelefonosPadre(padre, numeros, etiquetas);
        Usuario guardado = usuarioRepository.save(padre);
        log.info("Teléfonos actualizados para padre id={}, total={}", padreId, guardado.getTelefonos().size());
        return guardado;
    }

    @Transactional(rollbackFor = Exception.class)
    public Usuario actualizarPadre(Long direccionId, Long padreId,
            String nombre, String email, String usuario, String cedula, String rawPassword,
            List<String> numeros, List<String> etiquetas) {
        Usuario padre = obtenerPorId(direccionId, padreId);
        if (padre.getRoles().stream().noneMatch(r -> "ROLE_PADRE".equals(r.getNombre()))) {
            throw new IllegalArgumentException("La persona indicada no es un padre o encargado.");
        }
        String nombreLimpio = nombre == null ? "" : nombre.trim();
        if (nombreLimpio.isEmpty()) {
            throw new IllegalArgumentException("El nombre completo es obligatorio.");
        }
        if (nombreLimpio.length() > 100) {
            throw new IllegalArgumentException("El nombre completo no puede superar los 100 caracteres.");
        }
        String emailNorm = email == null || email.isBlank() ? null : email.trim().toLowerCase();
        if (emailNorm != null) {
            if (!emailNorm.contains("@")) {
                throw new IllegalArgumentException("Ingresa un correo electrónico válido.");
            }
            if (emailNorm.length() > 150) {
                throw new IllegalArgumentException("El correo electrónico no puede superar los 150 caracteres.");
            }
        }
        String usuarioNorm = usuario == null ? "" : usuario.trim().toLowerCase();
        if (usuarioNorm.isEmpty()) {
            throw new IllegalArgumentException("El usuario es obligatorio.");
        }
        if (usuarioNorm.length() > 60) {
            throw new IllegalArgumentException("El usuario no puede superar los 60 caracteres.");
        }
        String cedulaNorm = cedula != null && !cedula.isBlank() ? cedula.trim() : null;
        if (cedulaNorm != null && cedulaNorm.length() > 30) {
            throw new IllegalArgumentException("La cédula no puede superar los 30 caracteres.");
        }

        if (emailNorm != null) {
            usuarioRepository.findByEmailIgnoreCase(emailNorm)
                    .filter(otro -> !otro.getId().equals(padreId))
                    .ifPresent(otro -> {
                        throw new IllegalArgumentException("Ya existe otra persona con ese correo electrónico.");
                    });
        }
        usuarioRepository.findByUsuarioIgnoreCase(usuarioNorm)
                .filter(otro -> !otro.getId().equals(padreId))
                .ifPresent(otro -> {
                    throw new IllegalArgumentException("Ya existe otra persona con ese nombre de usuario.");
                });
        if (cedulaNorm != null) {
            String compacta = cedulaNorm.replaceAll("[^0-9a-zA-Z]", "").toLowerCase();
            if (!compacta.isEmpty()) {
                usuarioRepository.findIdByCedulaCompacta(compacta)
                        .filter(otroId -> !otroId.equals(padreId))
                        .ifPresent(otroId -> {
                            throw new IllegalArgumentException("Ya existe otra persona con esa cédula.");
                        });
            }
        }

        padre.setNombre(nombreLimpio);
        padre.setEmail(emailNorm);
        padre.setUsuario(usuarioNorm);
        padre.setCedula(cedulaNorm);
        if (rawPassword != null && !rawPassword.isBlank()) {
            padre.setPassword(passwordEncoder.encode(rawPassword));
        }

        aplicarTelefonosPadre(padre, numeros, etiquetas);
        Usuario guardado = usuarioRepository.save(padre);
        log.info("Encargado actualizado: id={}, nombre={}, telefonos={}",
                padreId, guardado.getNombre(), guardado.getTelefonos().size());
        return guardado;
    }

    private void aplicarTelefonosPadre(Usuario padre, List<String> numeros, List<String> etiquetas) {
        padre.getTelefonos().clear();
        Set<String> vistos = new HashSet<>();
        int orden = 0;
        String primero = null;
        if (numeros != null) {
            for (int i = 0; i < numeros.size(); i++) {
                String rawNum = numeros.get(i);
                if (rawNum == null || rawNum.isBlank()) {
                    continue;
                }
                String num = rawNum.trim();
                if (num.length() > 30) {
                    throw new IllegalArgumentException("Cada número de teléfono no puede superar los 30 caracteres.");
                }
                String clave = num.replaceAll("[\\s-]", "").toLowerCase();
                if (!vistos.add(clave)) {
                    continue;
                }
                String rawEtiq = (etiquetas != null && i < etiquetas.size()) ? etiquetas.get(i) : null;
                String etiq = (rawEtiq == null || rawEtiq.isBlank()) ? "Celular" : rawEtiq.trim();
                if (etiq.length() > 40) {
                    throw new IllegalArgumentException("La etiqueta del teléfono no puede superar los 40 caracteres.");
                }
                padre.getTelefonos().add(new TelefonoUsuario(padre, num, etiq, orden++));
                if (primero == null) {
                    primero = num;
                }
            }
        }
        padre.setTelefono(primero);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Materia> listarMateriasEspecialesActivas(Long direccionId) {
        return materiaRepository.findByDireccionIdAndActivoTrueAndEspecialTrueOrderByNombreAsc(direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Materia> listarMateriasEspecialesDeEstudiante(Long direccionId, Long estudianteId) {
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        return estudiante.getMateriasEspeciales().stream()
                .filter(m -> m.getDireccion() != null && direccionId.equals(m.getDireccion().getId()))
                .sorted(Comparator.comparing(Materia::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Materia> listarMateriasEspecialesPorIds(Long direccionId, List<Long> materiaIds) {
        if (materiaIds == null || materiaIds.isEmpty()) {
            return List.of();
        }
        List<Materia> resultado = new ArrayList<>();
        Set<Long> vistos = new HashSet<>();
        for (Long materiaId : materiaIds) {
            if (materiaId == null || !vistos.add(materiaId)) {
                continue;
            }
            materiaRepository.findByIdAndDireccionId(materiaId, direccionId)
                    .filter(m -> Boolean.TRUE.equals(m.getEspecial()))
                    .ifPresent(resultado::add);
        }
        resultado.sort(Comparator.comparing(Materia::getNombre, String.CASE_INSENSITIVE_ORDER));
        return resultado;
    }

    @Transactional(rollbackFor = Exception.class)
    public void sincronizarMateriasEspecialesEstudiante(Long direccionId, Long estudianteId, List<Long> materiaIds) {
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        if (!esEstudiante(estudiante.getRoles())) {
            throw new IllegalArgumentException("Estudiante no encontrado.");
        }
        Set<Long> yaAsignadas = estudiante.getMateriasEspeciales().stream()
                .filter(m -> m.getDireccion() != null && direccionId.equals(m.getDireccion().getId()))
                .map(Materia::getId)
                .collect(Collectors.toSet());
        estudiante.getMateriasEspeciales()
                .removeIf(m -> m.getDireccion() != null && direccionId.equals(m.getDireccion().getId()));
        if (materiaIds != null) {
            Set<Long> vistas = new HashSet<>();
            for (Long materiaId : materiaIds) {
                if (materiaId == null || !vistas.add(materiaId)) {
                    continue;
                }
                Materia materia = obtenerMateriaEspecialValida(direccionId, materiaId, yaAsignadas.contains(materiaId));
                estudiante.getMateriasEspeciales().add(materia);
            }
        }
        usuarioRepository.save(estudiante);
    }

    @Transactional(rollbackFor = Exception.class)
    public void agregarMateriaEspecialEstudiante(Long direccionId, Long estudianteId, Long materiaId) {
        if (materiaId == null) {
            throw new IllegalArgumentException("Selecciona una materia especial para agregar.");
        }
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        if (!esEstudiante(estudiante.getRoles())) {
            throw new IllegalArgumentException("Estudiante no encontrado.");
        }
        Materia materia = obtenerMateriaEspecialValida(direccionId, materiaId, false);
        if (estudiante.getMateriasEspeciales().stream().noneMatch(m -> m.getId().equals(materia.getId()))) {
            estudiante.getMateriasEspeciales().add(materia);
            usuarioRepository.save(estudiante);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void quitarMateriaEspecialEstudiante(Long direccionId, Long estudianteId, Long materiaId) {
        Usuario estudiante = obtenerPorId(direccionId, estudianteId);
        if (!esEstudiante(estudiante.getRoles())) {
            throw new IllegalArgumentException("Estudiante no encontrado.");
        }
        boolean removida = estudiante.getMateriasEspeciales().removeIf(
                m -> m.getId().equals(materiaId)
                        && m.getDireccion() != null
                        && direccionId.equals(m.getDireccion().getId()));
        if (removida) {
            usuarioRepository.save(estudiante);
        }
    }

    private Materia obtenerMateriaEspecialValida(Long direccionId, Long materiaId, boolean permitirExistente) {
        Materia materia = materiaRepository.findByIdAndDireccionId(materiaId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Materia especial no encontrada."));
        if (!permitirExistente && (!Boolean.TRUE.equals(materia.getEspecial()) || !Boolean.TRUE.equals(materia.getActivo()))) {
            throw new IllegalArgumentException("La materia seleccionada no está disponible como materia especial activa.");
        }
        return materia;
    }

    private Usuario resolverPersona(Long direccionId, Long id, String cedula, String email, String usuario) {
        if (id != null) {
            return obtenerPorId(direccionId, id);
        }
        Usuario porCedula = cedula == null ? null : usuarioRepository.findByCedula(cedula).orElse(null);
        Usuario porEmail = email == null ? null : usuarioRepository.findByEmail(email).orElse(null);
        Usuario porUsuario = usuarioRepository.findByUsuario(usuario).orElse(null);
        Usuario existente = primero(porCedula, porEmail, porUsuario);
        if (existente == null) {
            return new Usuario();
        }
        if (porCedula != null && porEmail != null && !porCedula.getId().equals(porEmail.getId())) {
            throw new IllegalArgumentException("La cédula y el correo pertenecen a personas distintas.");
        }
        if (porUsuario != null && !porUsuario.getId().equals(existente.getId())) {
            throw new IllegalArgumentException("Ese usuario ya pertenece a otra persona.");
        }
        return existente;
    }

    private static Usuario primero(Usuario... candidatos) {
        for (Usuario candidato : candidatos) {
            if (candidato != null) {
                return candidato;
            }
        }
        return null;
    }

    private static boolean esEstudiante(Set<Rol> roles) {
        return roles.stream().anyMatch(r -> "ROLE_ESTUDIANTE".equals(r.getNombre()));
    }
}
