package com.chavescr.nexa.config;

import java.text.Normalizer;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.EstadoMatricula;
import com.chavescr.nexa.entity.Institucion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.TipoMateria;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.InstitucionRepository;
import com.chavescr.nexa.repository.MateriaRepository;
import com.chavescr.nexa.repository.MatriculaEstudianteRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.RolRepository;
import com.chavescr.nexa.repository.TipoMateriaRepository;
import com.chavescr.nexa.repository.UsuarioRepository;
import com.chavescr.nexa.service.EstudiantePeriodoService;

/**
 * Inicializa datos de ejemplo al arrancar en perfil "dev".
 * Es idempotente: verifica la existencia antes de insertar,
 * por lo que es seguro reiniciar la aplicación sin duplicar datos.
 * 
 * docker exec -i nexa_db_dev psql -U postgres -d nexa -c "
 * TRUNCATE TABLE usuario_roles, usuario_direcciones, usuarios RESTART
 * IDENTITY CASCADE;
 * TRUNCATE TABLE roles RESTART IDENTITY CASCADE;
 * TRUNCATE TABLE direcciones RESTART IDENTITY CASCADE;
 * "
 */
@Component
@Profile("dev")
@Order(10)
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private static final String[] NOMBRES_PERSONAS = {
            "Carlos", "Luis", "José", "Juan", "Pedro", "Miguel", "Fernando", "Ricardo", "Eduardo", "Alberto",
            "Roberto", "Manuel", "Francisco", "Gustavo", "Rodrigo", "Sergio", "Mario", "Víctor", "Óscar", "Raúl",
            "María", "Ana", "Laura", "Carmen", "Patricia", "Silvia", "Mónica", "Adriana", "Gabriela", "Daniela",
            "Andrea", "Paola", "Karla", "Vanessa", "Melissa", "Tatiana", "Ivannia", "Yendry", "Priscilla", "Natalia"
    };

    private static final String[] APELLIDOS_PERSONAS = {
            "Rodríguez", "González", "Hernández", "Pérez", "Sánchez", "Ramírez", "Torres", "Flores", "Rivera", "Gómez",
            "Díaz", "Reyes", "Morales", "Cruz", "Ortiz", "Gutiérrez", "Chavarría", "Solís", "Barrantes", "Mora",
            "Vargas", "Castro", "Jiménez", "Rojas", "Alvarado", "Segura", "Zamora", "Quesada", "Brenes", "Araya"
    };

    private final RolRepository rolRepository;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final NivelAcademicoRepository nivelAcademicoRepository;
    private final InstitucionRepository institucionRepository;
    private final MatriculaEstudianteRepository matriculaEstudianteRepository;
    private final PasswordEncoder passwordEncoder;
    private final EstudiantePeriodoService estudiantePeriodoService;

    public DataInitializer(RolRepository rolRepository,
            DireccionRepository direccionRepository,
            UsuarioRepository usuarioRepository,
            NivelAcademicoRepository nivelAcademicoRepository,
            InstitucionRepository institucionRepository,
            MatriculaEstudianteRepository matriculaEstudianteRepository,
            PasswordEncoder passwordEncoder,
            EstudiantePeriodoService estudiantePeriodoService) {
        this.rolRepository = rolRepository;
        this.direccionRepository = direccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.nivelAcademicoRepository = nivelAcademicoRepository;
        this.institucionRepository = institucionRepository;
        this.matriculaEstudianteRepository = matriculaEstudianteRepository;
        this.passwordEncoder = passwordEncoder;
        this.estudiantePeriodoService = estudiantePeriodoService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        log.info("=== [DataInitializer] Verificando datos iniciales ===");

        // ── 1. Roles ──────────────────────────────────────────────────────────
        Rol rolAdmin = crearRolSiNoExiste("ROLE_ADMIN");
        Rol rolDirector = crearRolSiNoExiste("ROLE_DIRECTOR");
        Rol rolDocente = crearRolSiNoExiste("ROLE_DOCENTE");
        Rol rolPadre = crearRolSiNoExiste("ROLE_PADRE");
        Rol rolEstudiante = crearRolSiNoExiste("ROLE_ESTUDIANTE");
        Rol rolSystemConfig = crearRolSiNoExiste("ROLE_SYSTEM_CONFIG");

        // ── 2. Direcciones ──────────────────────────────────────────────────
        // El código (presupuestario) es la llave de idempotencia; la cédula jurídica es la
        // que usa Nube Nexa para nombrar la carpeta de archivos de la institución.
        Direccion instAlpha = crearDireccionSiNoExiste("Liceo Alpha", "1790012301001", "3-007-045001",
                "Av. Principal 100");
        Direccion instBeta = crearDireccionSiNoExiste("Colegio Beta", "1790098765001", "3-007-045002",
                "Calle Secundaria 200");
        Direccion instGamma = crearDireccionSiNoExiste("Escuela Gamma", "9000123456-1", "3-007-045003",
                "Zona Industrial 300");

        // ── 3. Usuarios ───────────────────────────────────────────────────────
        Usuario admin = crearUsuarioSiNoExiste(
                "Alejandro Chaves", "admin@empresa.com", "admin",
                "1-2345-6789", "admin", true,
                Set.of(rolAdmin, rolSystemConfig), Set.of(instAlpha, instBeta, instGamma));
        asegurarRol(admin, rolSystemConfig);

        Usuario aaron = crearUsuarioSiNoExiste(
                "Aaron Alfaro Zamora", "aaronalfarozamora@gmail.com", "aaron",
                "1-1111-1111", "aaron1234", true,
                Set.of(rolAdmin, rolSystemConfig), Set.of(instAlpha, instBeta, instGamma));
        asegurarRol(aaron, rolAdmin);
        asegurarRol(aaron, rolSystemConfig);

        Usuario usuarioDirector = crearUsuarioSiNoExiste(
                "María González", "maria@empresa.com", "director",
                "2-3456-7890", "123", true,
                Set.of(rolDirector), Set.of(instAlpha));
        actualizarCredenciales(usuarioDirector, "director", "123");

        crearUsuarioSiNoExiste(
                "Carlos López", "carlos@empresa.com", "carlos.lopez",
                "3-4567-8901", "user1234", true,
                Set.of(rolDocente), Set.of(instBeta));

        crearUsuarioSiNoExiste(
                "Ana Rodríguez", "ana@empresa.com", "ana.rodriguez",
                "4-5678-9012", "user1234", true,
                Set.of(rolDirector, rolDocente), Set.of(instAlpha, instGamma));

        crearUsuarioSiNoExiste(
                "Luis Pérez", "luis@empresa.com", "luis.perez",
                "5-6789-0123", "user1234", false, // inactivo
                Set.of(rolDocente), Set.of(instGamma));

        Usuario rosa = crearUsuarioSiNoExiste(
                "Rosa Jiménez", "rosa@empresa.com", "rosa.jimenez",
                "6-7890-1234", "user1234", true,
                Set.of(rolPadre), Set.of(instAlpha));

        Usuario manuel = crearUsuarioSiNoExiste(
                "Manuel Alpízar", "manuel.alpizar@empresa.com", "manuel.alpizar",
                "9-6789-0123", "user1234", true,
                Set.of(rolPadre), Set.of(instAlpha));

        Usuario jorge = crearUsuarioSiNoExiste(
                "Jorge Salas", "jorge@empresa.com", "jorge.salas",
                "7-8901-2345", "user1234", true,
                Set.of(rolPadre), Set.of(instBeta));

        Usuario marcela = crearUsuarioSiNoExiste(
                "Marcela Vindas", "marcela@empresa.com", "marcela.vindas",
                "8-9012-3456", "user1234", true,
                Set.of(rolPadre), Set.of(instGamma));

        Usuario sofia = crearUsuarioSiNoExiste(
                "Sofía Alpízar Soto", "sofia.alpizar@empresa.com", "sofia.alpizar",
                "9-0123-4567", "user1234", true,
                Set.of(rolEstudiante), Set.of(instAlpha));

        Usuario diego = crearUsuarioSiNoExiste(
                "Diego Ramírez Vargas", "diego.ramirez@empresa.com", "diego.ramirez",
                "9-1234-5678", "user1234", true,
                Set.of(rolEstudiante), Set.of(instAlpha));

        Usuario valeria = crearUsuarioSiNoExiste(
                "Valeria Solano Mora", "valeria.solano@empresa.com", "valeria.solano",
                "9-2345-6789", "user1234", true,
                Set.of(rolEstudiante), Set.of(instBeta));

        Usuario kevin = crearUsuarioSiNoExiste(
                "Kevin Araya Castro", "kevin.araya@empresa.com", "kevin.araya",
                "9-3456-7890", "user1234", true,
                Set.of(rolEstudiante), Set.of(instBeta));

        Usuario fernanda = crearUsuarioSiNoExiste(
                "Fernanda Quesada Brenes", "fernanda.quesada@empresa.com", "fernanda.quesada",
                "9-4567-8901", "user1234", true,
                Set.of(rolEstudiante), Set.of(instGamma));

        Usuario andres = crearUsuarioSiNoExiste(
                "Andrés Mata Rojas", "andres.mata@empresa.com", "andres.mata",
                "9-5678-9012", "user1234", true,
                Set.of(rolEstudiante), Set.of(instGamma));

        // ── 3.1 Secciones y período de matrícula de los estudiantes creados a mano ──
        List<NivelAcademico> nivelesAlpha = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(instAlpha.getId());
        asignarSeccionFaltante(sofia, nivelesAlpha, 0);
        asignarAnioMatriculaFaltante(instAlpha, sofia, 0);
        asignarSeccionFaltante(diego, nivelesAlpha, 1);
        asignarAnioMatriculaFaltante(instAlpha, diego, 2);
        List<NivelAcademico> nivelesBeta = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(instBeta.getId());
        asignarSeccionFaltante(valeria, nivelesBeta, 0);
        asignarAnioMatriculaFaltante(instBeta, valeria, 0);
        asignarSeccionFaltante(kevin, nivelesBeta, 1);
        asignarAnioMatriculaFaltante(instBeta, kevin, 2);
        List<NivelAcademico> nivelesGamma = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(instGamma.getId());
        asignarSeccionFaltante(fernanda, nivelesGamma, 0);
        asignarAnioMatriculaFaltante(instGamma, fernanda, 0);
        asignarSeccionFaltante(andres, nivelesGamma, 1);
        asignarAnioMatriculaFaltante(instGamma, andres, 2);

        // ── 3.2 Docentes con más de una dirección asociada ──────────────────
        // Un docente puede impartir materias en varios colegios a la vez.
        // Se calculan los tres grupos de candidatos ANTES de guardar ninguno: si se
        // guardara uno por uno, un docente recién vinculado a "destino" podría colarse
        // como candidato de la siguiente llamada (cuyo "origen" es ese mismo "destino").
        List<Usuario> paraBeta = docentesElegiblesParaSegundaDireccion(rolDocente, instAlpha, instBeta, 2);
        List<Usuario> paraGamma = docentesElegiblesParaSegundaDireccion(rolDocente, instBeta, instGamma, 2);
        List<Usuario> paraAlpha = docentesElegiblesParaSegundaDireccion(rolDocente, instGamma, instAlpha, 2);
        agregarDireccionADocentes(paraBeta, instBeta);
        agregarDireccionADocentes(paraGamma, instGamma);
        agregarDireccionADocentes(paraAlpha, instAlpha);

        // ── 4. Relación Padres-Estudiantes ───────────────────────────────────
        // Rosa tiene dos estudiantes; Sofía tiene dos padres (Rosa y Manuel).
        vincularPadreEstudiante(rosa, sofia);
        vincularPadreEstudiante(rosa, diego);
        vincularPadreEstudiante(manuel, sofia);
        vincularPadreEstudiante(jorge, valeria);
        vincularPadreEstudiante(jorge, kevin);
        vincularPadreEstudiante(marcela, fernanda);
        vincularPadreEstudiante(marcela, andres);

        // ── 5. Estudiantes adicionales (mínimo 30 por dirección) ───────────
        List<Usuario> estudiantesGenerados = new ArrayList<>();
        estudiantesGenerados.addAll(generarEstudiantes(instAlpha, rolEstudiante, 28, 0));
        estudiantesGenerados.addAll(generarEstudiantes(instBeta, rolEstudiante, 28, 28));
        estudiantesGenerados.addAll(generarEstudiantes(instGamma, rolEstudiante, 28, 56));

        // ── 6. Padres adicionales (mínimo 50 en total) ────────────────────────
        List<Usuario> padresGenerados = generarPadres(rolPadre, 56, 500);

        // ── 7. Asignar 1 o 2 padres a cada estudiante que aún no tenga ────────
        // Los padres se comparten en un mismo pool entre direcciones, así que un
        // padre puede terminar con hijos en más de una dirección.
        List<Usuario> todosLosPadres = new ArrayList<>(List.of(rosa, manuel, jorge, marcela));
        todosLosPadres.addAll(padresGenerados);
        List<Usuario> todosLosEstudiantes = new ArrayList<>(List.of(sofia, diego, valeria, kevin, fernanda, andres));
        todosLosEstudiantes.addAll(estudiantesGenerados);
        asignarPadresFaltantes(todosLosEstudiantes, todosLosPadres);
        asignarNombresSeparadosEstudiantes(todosLosEstudiantes);

        // ── 8. Prematrículas y borradores de matrícula de ejemplo ────────────
        sembrarPrematriculasYBorradores(instAlpha, nivelesAlpha);

        log.info("=== [DataInitializer] Datos iniciales listos ===");
    }

    private void asignarNombresSeparadosEstudiantes(List<Usuario> estudiantes) {
        for (Usuario e : estudiantes) {
            if (e.getPrimerNombre() != null || e.getNombre() == null || e.getNombre().isBlank()) {
                continue;
            }
            String[] partes = com.chavescr.nexa.service.PersonalService.descomponerNombre(e.getNombre());
            e.setPrimerNombre(partes[0]);
            e.setSegundoNombre(partes[1]);
            e.setPrimerApellido(partes[2]);
            e.setSegundoApellido(partes[3]);
            usuarioRepository.save(e);
        }
    }

    private void sembrarPrematriculasYBorradores(Direccion direccion, List<NivelAcademico> niveles) {
        if (matriculaEstudianteRepository.countByDireccionId(direccion.getId()) > 0) {
            return;
        }
        int anioActual = Year.now().getValue();
        NivelAcademico primero = niveles.isEmpty() ? null : niveles.get(0);
        NivelAcademico segundo = niveles.size() > 1 ? niveles.get(1) : primero;

        crearRegistroMatricula(direccion, EstadoMatricula.PREMATRICULA,
                "Camila Herrera Vindas", "1-9001-0001", "camila.herrera@ejemplo.com", "camila.herrera",
                primero, anioActual);
        crearRegistroMatricula(direccion, EstadoMatricula.PREMATRICULA,
                "Sebastián Mora Campos", "1-9002-0002", "sebastian.mora@ejemplo.com", "sebastian.mora",
                segundo, anioActual + 1);
        crearRegistroMatricula(direccion, EstadoMatricula.PREMATRICULA,
                "Luciana Castro Araya", "1-9003-0003", null, null,
                null, anioActual);

        crearRegistroMatricula(direccion, EstadoMatricula.BORRADOR,
                "Mateo Quirós Vargas", "1-9004-0004", "mateo.quiros@ejemplo.com", "mateo.quiros",
                primero, anioActual);
        crearRegistroMatricula(direccion, EstadoMatricula.BORRADOR,
                "Isabella Solís Brenes", "1-9005-0005", null, null,
                null, anioActual);
    }

    private void crearRegistroMatricula(Direccion direccion, EstadoMatricula estado, String nombre,
            String cedula, String email, String usuario, NivelAcademico nivel, int anio) {
        MatriculaEstudiante m = new MatriculaEstudiante();
        m.setDireccion(direccion);
        m.setEstado(estado);
        String[] partes = com.chavescr.nexa.service.PersonalService.descomponerNombre(nombre);
        m.setPrimerNombre(partes[0]);
        m.setSegundoNombre(partes[1]);
        m.setPrimerApellido(partes[2]);
        m.setSegundoApellido(partes[3]);
        m.setNombre(nombre);
        m.setCedula(cedula);
        m.setEmail(email);
        m.setUsuario(usuario);
        m.setNivelAcademico(nivel);
        m.setAnioMatricula(anio);
        m.setActivo(true);
        matriculaEstudianteRepository.save(m);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Rol crearRolSiNoExiste(String nombre) {
        return rolRepository.findByNombre(nombre).orElseGet(() -> {
            Rol rol = new Rol(nombre);
            rolRepository.save(rol);
            log.info("  [ROL creado] {}", nombre);
            return rol;
        });
    }

    private Direccion crearDireccionSiNoExiste(String nombre, String codigo, String cedula, String direccion) {
        Direccion registro = direccionRepository.findByCodigo(codigo)
                .or(() -> direccionRepository.findByCedula(cedula))
                .orElseGet(() -> {
                    Direccion inst = new Direccion(nombre, codigo);
                    inst.setCedula(cedula);
                    inst.setDireccion(direccion);
                    direccionRepository.save(inst);
                    log.info("  [DIRECCION creada] {}", nombre);
                    return inst;
                });
        asegurarCedula(registro, cedula);
        return registro;
    }

    /**
     * Las BD de desarrollo sembradas antes de que Nube Nexa usara la cédula quedaron sin ella
     * (en la dirección y en la institución que se generó a partir de esta). Se completa solo
     * si falta y si ningún otro registro la usa ya, para no chocar con la restricción unique.
     */
    private void asegurarCedula(Direccion direccion, String cedula) {
        if (direccion.getCedula() == null && direccionRepository.findByCedula(cedula).isEmpty()) {
            direccion.setCedula(cedula);
            direccionRepository.save(direccion);
            log.info("  [DIRECCION cédula asignada] {} -> {}", direccion.getNombre(), cedula);
        }
        Institucion institucion = direccion.getInstitucion();
        if (institucion != null && institucion.getCedula() == null
                && institucionRepository.findByCedula(cedula).isEmpty()) {
            institucion.setCedula(cedula);
            institucionRepository.save(institucion);
            log.info("  [INSTITUCION cédula asignada] {} -> {}", institucion.getNombre(), cedula);
        }
    }

    private Usuario crearUsuarioSiNoExiste(String nombre, String email, String usuario,
            String cedula, String rawPassword, boolean activo,
            Set<Rol> roles, Set<Direccion> direcciones) {
        Optional<Usuario> existente = usuarioRepository.findByEmail(email);
        if (existente.isPresent()) {
            log.info("  [USUARIO ya existe] {}", email);
            return existente.get();
        }
        Usuario u = new Usuario();
        u.setNombre(nombre);
        u.setEmail(email);
        u.setUsuario(usuario);
        u.setCedula(cedula);
        u.setPassword(passwordEncoder.encode(rawPassword));
        u.setActivo(activo);
        // Copias mutables: los llamadores suelen pasar Set.of(...) (inmutable), y más adelante en el
        // seeding se hace .add() sobre estas mismas colecciones (ej. agregarDireccionADocentes,
        // asignarPadresFaltantes) — asignar el Set.of(...) tal cual revienta con
        // UnsupportedOperationException la primera vez que la base arranca realmente vacía.
        u.setRoles(new HashSet<>(roles));
        u.setDirecciones(new HashSet<>(direcciones));
        usuarioRepository.save(u);
        log.info("  [USUARIO creado] {} / {} ({})", email, usuario, activo ? "activo" : "inactivo");
        return u;
    }

    /** El usuario ya creado no recibe roles nuevos; este paso los agrega sin quitar los que tiene. */
    private void asegurarRol(Usuario usuario, Rol rol) {
        if (usuario.getRoles().stream().anyMatch(r -> rol.getNombre().equals(r.getNombre()))) {
            return;
        }
        usuario.getRoles().add(rol);
        usuarioRepository.save(usuario);
        log.info("  [ROL asignado] {} -> {}", usuario.getEmail(), rol.getNombre());
    }

    private void actualizarCredenciales(Usuario usuario, String handle, String rawPassword) {
        if (handle.equals(usuario.getUsuario()) && passwordEncoder.matches(rawPassword, usuario.getPassword())) {
            return;
        }
        usuario.setUsuario(handle);
        usuario.setPassword(passwordEncoder.encode(rawPassword));
        usuarioRepository.save(usuario);
        log.info("  [USUARIO actualizado] {} / {}", usuario.getEmail(), handle);
    }

    private void vincularPadreEstudiante(Usuario padre, Usuario estudiante) {
        if (usuarioRepository.existeVinculoPadreEstudiante(padre.getId(), estudiante.getId())) {
            return;
        }
        padre.getEstudiantes().add(estudiante);
        usuarioRepository.save(padre);
        log.info("  [VINCULO creado] {} (padre) -> {} (estudiante)", padre.getEmail(), estudiante.getEmail());
    }

    /**
     * Genera {@code cantidad} estudiantes de relleno para una dirección, combinando
     * nombres/apellidos de ejemplo. {@code offset} debe ser distinto por dirección
     * (y del rango usado por {@link #generarPadres}) para que los correos/cédulas
     * generados no colisionen entre sí.
     */
    private List<Usuario> generarEstudiantes(Direccion direccion, Rol rolEstudiante, int cantidad, int offset) {
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccion.getId());
        List<Usuario> generados = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            Usuario estudiante = generarPersona(offset + i, rolEstudiante, Set.of(direccion));
            asignarSeccionFaltante(estudiante, niveles, i);
            asignarAnioMatriculaFaltante(direccion, estudiante, i);
            generados.add(estudiante);
        }
        return generados;
    }

    /**
     * Asocia un año de ejemplo a los estudiantes que aún no tienen período,
     * repartiendo entre el año actual y los dos anteriores si esos años existen
     * en Configuración académica.
     */
    private void asignarAnioMatriculaFaltante(Direccion direccion, Usuario estudiante, int indice) {
        if (estudiante.getId() == null
                || !estudiantePeriodoService.aniosDe(direccion.getId(), estudiante.getId()).isEmpty()) {
            return;
        }
        int anioActual = Year.now().getValue();
        int[] anios = { anioActual, anioActual, anioActual - 1, anioActual - 2 };
        int elegido = anios[indice % anios.length];
        if (!estudiantePeriodoService.existeAnioConfigurado(direccion.getId(), elegido)) {
            Integer activo = estudiantePeriodoService.anioActivo(direccion.getId());
            if (activo == null) {
                return;
            }
            elegido = activo;
        }
        estudiantePeriodoService.asociar(direccion.getId(), estudiante, elegido);
    }

    /**
     * Asigna una sección (grado + sección) activa de la dirección a un estudiante
     * que aún no tenga una, repartiéndolos de forma rotativa entre las secciones
     * disponibles. Si la dirección no tiene secciones configuradas, no hace nada.
     */
    private void asignarSeccionFaltante(Usuario estudiante, List<NivelAcademico> niveles, int indice) {
        if (estudiante.getNivelAcademico() != null || niveles.isEmpty()) {
            return;
        }
        estudiante.setNivelAcademico(niveles.get(indice % niveles.size()));
        usuarioRepository.save(estudiante);
    }

    /**
     * Elige hasta {@code cantidad} docentes activos de {@code origen} que aún no
     * pertenezcan a {@code destino}, para reflejar el caso de uso de un docente que
     * imparte materias en más de un colegio. No guarda nada todavía (ver
     * {@link #agregarDireccionADocentes}).
     */
    private List<Usuario> docentesElegiblesParaSegundaDireccion(Rol rolDocente, Direccion origen,
            Direccion destino, int cantidad) {
        return usuarioRepository
                .findActivosByDireccionIdAndRol(origen.getId(), rolDocente.getNombre())
                .stream()
                .filter(docente -> !docente.getDirecciones().contains(destino))
                .limit(cantidad)
                .toList();
    }

    /** Idempotente: si el docente ya pertenece a la dirección, no duplica nada. */
    private void agregarDireccionADocentes(List<Usuario> docentes, Direccion direccion) {
        for (Usuario docente : docentes) {
            if (docente.getDirecciones().add(direccion)) {
                usuarioRepository.save(docente);
                log.info("  [DOCENTE multi-dirección] {} ahora también en {}", docente.getNombre(),
                        direccion.getNombre());
            }
        }
    }

    /**
     * Genera {@code cantidad} padres de relleno, sin dirección asignada de entrada.
     * Su(s) dirección(es) se completan luego en {@link #asignarPadresFaltantes},
     * a medida que se les vincula con estudiantes de una u otra dirección.
     */
    private List<Usuario> generarPadres(Rol rolPadre, int cantidad, int offset) {
        List<Usuario> generados = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            generados.add(generarPersona(offset + i, rolPadre, new HashSet<>()));
        }
        return generados;
    }

    private Usuario generarPersona(int idx, Rol rol, Set<Direccion> direcciones) {
        String nombre = NOMBRES_PERSONAS[idx % NOMBRES_PERSONAS.length];
        String apellido1 = APELLIDOS_PERSONAS[idx % APELLIDOS_PERSONAS.length];
        String apellido2 = APELLIDOS_PERSONAS[(idx + 11) % APELLIDOS_PERSONAS.length];
        String nombreCompleto = nombre + " " + apellido1 + " " + apellido2;
        String usuarioHandle = normalizarParaHandle(nombre) + "." + normalizarParaHandle(apellido1) + idx;
        String email = usuarioHandle + "@empresa.com";
        String cedula = "9-" + String.format("%04d", idx) + "-" + String.format("%04d", 9999 - idx);

        return crearUsuarioSiNoExiste(nombreCompleto, email, usuarioHandle,
                cedula, "user1234", true, Set.of(rol), direcciones);
    }

    /**
     * Asegura que cada estudiante tenga 1 o 2 padres. Los que ya tienen al menos uno
     * (vínculos deliberados de la sección 4) se dejan intactos; al resto se le asignan
     * padres al azar (con semilla fija para que el resultado sea el mismo en cada
     * reinicio) tomados del mismo pool compartido entre direcciones.
     */
    private void asignarPadresFaltantes(List<Usuario> estudiantes, List<Usuario> padres) {
        Random random = new Random(42);
        for (Usuario estudiante : estudiantes) {
            if (!usuarioRepository.findPadresByEstudianteId(estudiante.getId()).isEmpty()) {
                continue;
            }
            int cantidadPadres = random.nextInt(2) + 1; // 1 o 2
            List<Usuario> disponibles = new ArrayList<>(padres);
            Collections.shuffle(disponibles, random);
            for (int i = 0; i < cantidadPadres; i++) {
                Usuario padre = disponibles.get(i);
                vincularPadreEstudiante(padre, estudiante);
                asegurarDireccionDelPadre(padre, estudiante);
            }
        }
    }

    private void asegurarDireccionDelPadre(Usuario padre, Usuario estudiante) {
        for (Direccion inst : estudiante.getDirecciones()) {
            if (padre.getDirecciones().stream().noneMatch(i -> i.getId().equals(inst.getId()))) {
                padre.getDirecciones().add(inst);
                usuarioRepository.save(padre);
            }
        }
    }

    private String normalizarParaHandle(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase();
    }
}
