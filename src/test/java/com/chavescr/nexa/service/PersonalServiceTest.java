package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.DocenteBloqueoLeccionRepository;
import com.chavescr.nexa.repository.DocenteGuiaRepository;
import com.chavescr.nexa.repository.DocenteMateriaRepository;
import com.chavescr.nexa.repository.MateriaRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.RolRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@ExtendWith(MockitoExtension.class)
class PersonalServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private RolRepository rolRepository;
    @Mock
    private DireccionRepository direccionRepository;
    @Mock
    private NivelAcademicoRepository nivelAcademicoRepository;
    @Mock
    private DocenteMateriaRepository docenteMateriaRepository;
    @Mock
    private DocenteGuiaRepository docenteGuiaRepository;
    @Mock
    private DocenteBloqueoLeccionRepository docenteBloqueoLeccionRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private EstudiantePeriodoService estudiantePeriodoService;
    @Mock
    private MateriaRepository materiaRepository;

    private PersonalService service;

    @BeforeEach
    void setUp() {
        service = new PersonalService(
                usuarioRepository,
                rolRepository,
                direccionRepository,
                nivelAcademicoRepository,
                docenteMateriaRepository,
                docenteGuiaRepository,
                docenteBloqueoLeccionRepository,
                passwordEncoder,
                estudiantePeriodoService,
                materiaRepository);
    }

    @Test
    void guardarPadreSinCorreoGuardaConEmailNuloYNoBuscaPorEmail() {
        Direccion dir = direccion(1L);
        Rol rolPadre = rol(4L, "ROLE_PADRE");

        when(direccionRepository.findById(1L)).thenReturn(Optional.of(dir));
        when(usuarioRepository.findByCedula("206760966")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsuario("silvia.arguedas")).thenReturn(Optional.empty());
        when(rolRepository.findById(4L)).thenReturn(Optional.of(rolPadre));
        when(passwordEncoder.encode("ClaveSegura1!")).thenReturn("HASH");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            u.setId(40L);
            return u;
        });

        Usuario guardado = service.guardar(
                1L, null, "SILVIA ELENA ARGUEDAS ARROYO", null, "silvia.arguedas",
                "206760966", "ClaveSegura1!", true, List.of(4L));

        assertEquals(40L, guardado.getId());
        assertNull(guardado.getEmail());
        assertEquals("silvia.arguedas", guardado.getUsuario());
        verify(usuarioRepository, never()).findByEmail(any());
    }

    @Test
    void guardarPadreConCorreoEnBlancoNormalizaANulo() {
        Direccion dir = direccion(1L);
        Rol rolPadre = rol(4L, "ROLE_PADRE");

        when(direccionRepository.findById(1L)).thenReturn(Optional.of(dir));
        when(usuarioRepository.findByUsuario("maria.perez")).thenReturn(Optional.empty());
        when(rolRepository.findById(4L)).thenReturn(Optional.of(rolPadre));
        when(passwordEncoder.encode("Clave123!")).thenReturn("HASH");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario guardado = service.guardar(
                1L, null, "María Pérez", "   ", "maria.perez",
                null, "Clave123!", true, List.of(4L));

        assertNull(guardado.getEmail());
        verify(usuarioRepository, never()).findByEmail(any());
    }

    @Test
    void guardarPadreConCorreoInvalidoRechaza() {
        Direccion dir = direccion(1L);
        when(direccionRepository.findById(1L)).thenReturn(Optional.of(dir));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.guardar(1L, null, "María Pérez", "correo-sin-arroba", "maria.perez",
                        null, "Clave123!", true, List.of(4L)));

        assertTrue(ex.getMessage().contains("correo electrónico válido"));
    }

    @Test
    void actualizarPadrePermiteQuitarCorreo() {
        Direccion dir = direccion(1L);
        Usuario padre = usuarioConRol(30L, dir, "ROLE_PADRE", "antiguo@ejemplo.cr", "padre.uno");

        when(usuarioRepository.findById(30L)).thenReturn(Optional.of(padre));
        when(usuarioRepository.findByUsuarioIgnoreCase("padre.uno")).thenReturn(Optional.of(padre));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario actualizado = service.actualizarPadre(
                1L, 30L, "Padre Uno", "", "padre.uno", null, null, List.of("8841-2390"), List.of("Celular"));

        assertNull(actualizado.getEmail());
        assertEquals("8841-2390", actualizado.getTelefono());
        verify(usuarioRepository, never()).findByEmailIgnoreCase(any());
    }

    @Test
    void actualizarPadreRechazaCorreoDuplicadoSiSeIndica() {
        Direccion dir = direccion(1L);
        Usuario padre = usuarioConRol(30L, dir, "ROLE_PADRE", null, "padre.uno");
        Usuario otro = usuarioConRol(31L, dir, "ROLE_PADRE", "ocupado@ejemplo.cr", "padre.dos");

        when(usuarioRepository.findById(30L)).thenReturn(Optional.of(padre));
        when(usuarioRepository.findByEmailIgnoreCase("ocupado@ejemplo.cr")).thenReturn(Optional.of(otro));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.actualizarPadre(
                        1L, 30L, "Padre Uno", "ocupado@ejemplo.cr", "padre.uno", null, null, null, null));

        assertTrue(ex.getMessage().contains("correo electrónico"));
    }

    @Test
    void actualizarPadreRechazaCorreoSinArroba() {
        Direccion dir = direccion(1L);
        Usuario padre = usuarioConRol(30L, dir, "ROLE_PADRE", null, "padre.uno");
        when(usuarioRepository.findById(30L)).thenReturn(Optional.of(padre));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.actualizarPadre(
                        1L, 30L, "Padre Uno", "invalido", "padre.uno", null, null, null, null));

        assertTrue(ex.getMessage().contains("correo electrónico válido"));
    }

    @Test
    void actualizarCampoEstudiantePermiteDejarCorreoVacio() {
        Direccion dir = direccion(1L);
        Usuario est = usuarioConRol(50L, dir, "ROLE_ESTUDIANTE", "est@est.mep.go.cr", "est.uno");

        when(usuarioRepository.findById(50L)).thenReturn(Optional.of(est));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario actualizado = service.actualizarCampoEstudiante(1L, 50L, "email", "   ");

        assertNull(actualizado.getEmail());
        verify(usuarioRepository, never()).findByEmail(any());
    }

    @Test
    void actualizarCampoEstudianteRechazaCorreoInvalido() {
        Direccion dir = direccion(1L);
        Usuario est = usuarioConRol(50L, dir, "ROLE_ESTUDIANTE", null, "est.uno");
        when(usuarioRepository.findById(50L)).thenReturn(Optional.of(est));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.actualizarCampoEstudiante(1L, 50L, "email", "sin-arroba"));

        assertTrue(ex.getMessage().contains("correo electrónico válido"));
    }

    @Test
    void actualizarCampoEstudianteRechazaCorreoDuplicado() {
        Direccion dir = direccion(1L);
        Usuario est = usuarioConRol(50L, dir, "ROLE_ESTUDIANTE", null, "est.uno");
        Usuario otro = usuarioConRol(51L, dir, "ROLE_ESTUDIANTE", "repetido@est.mep.go.cr", "est.dos");

        when(usuarioRepository.findById(50L)).thenReturn(Optional.of(est));
        when(usuarioRepository.findByEmail("repetido@est.mep.go.cr")).thenReturn(Optional.of(otro));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.actualizarCampoEstudiante(1L, 50L, "email", "repetido@est.mep.go.cr"));

        assertTrue(ex.getMessage().contains("correo electrónico"));
    }

    private static Direccion direccion(Long id) {
        Direccion d = new Direccion();
        d.setId(id);
        d.setNombre("Liceo Alpha");
        return d;
    }

    private static Rol rol(Long id, String nombre) {
        Rol r = new Rol();
        r.setId(id);
        r.setNombre(nombre);
        return r;
    }

    private static Usuario usuarioConRol(Long id, Direccion dir, String rolNombre, String email, String usuario) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre("Persona Prueba");
        u.setEmail(email);
        u.setUsuario(usuario);
        u.setActivo(true);
        u.setRoles(new HashSet<>(Set.of(rol(1L, rolNombre))));
        u.setDirecciones(new HashSet<>(Set.of(dir)));
        return u;
    }
}
