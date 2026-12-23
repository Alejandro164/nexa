package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MiembroPlanTrabajoRepository;
import com.chavescr.nexa.repository.PlanTrabajoRepository;
import com.chavescr.nexa.repository.RolRepository;
import com.chavescr.nexa.repository.TareaPlanTrabajoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;
import com.chavescr.nexa.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class UsuarioCorreoOpcionalTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private RolRepository rolRepository;
    @Mock
    private DireccionRepository direccionRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private PlanTrabajoRepository planTrabajoRepository;
    @Mock
    private MiembroPlanTrabajoRepository miembroPlanTrabajoRepository;
    @Mock
    private TareaPlanTrabajoRepository tareaPlanTrabajoRepository;

    @Test
    void usuarioSinCorreoUsaUsuarioComoUsernameYCustomUserDetailsNoFalla() {
        Usuario u = usuarioSinCorreo(10L, "Silvia Arguedas", "silvia.arguedas", "206760966", "ROLE_PADRE");

        assertEquals("silvia.arguedas", u.getUsername());
        CustomUserDetails details = new CustomUserDetails(u);
        assertEquals("silvia.arguedas", details.getUsername());
        assertNull(details.getEmail());
    }

    @Test
    void usuarioServiceListarTodosConFiltroNoFallaConUsuariosSinCorreo() {
        Usuario sinCorreo = usuarioSinCorreo(10L, "Silvia Arguedas", "silvia.arguedas", "206760966", "ROLE_PADRE");
        Usuario conCorreo = usuarioSinCorreo(11L, "Carlos López", "carlos.lopez", "111111111", "ROLE_DOCENTE");
        conCorreo.setEmail("carlos@nexa.cr");

        when(usuarioRepository.findAllWithDirecciones()).thenReturn(List.of(sinCorreo, conCorreo));

        UsuarioService service = new UsuarioService(
                usuarioRepository, rolRepository, direccionRepository, passwordEncoder);

        List<Usuario> porNombre = service.listarTodosConDirecciones("silvia");
        assertEquals(1, porNombre.size());
        assertEquals(10L, porNombre.get(0).getId());

        List<Usuario> porCorreo = service.listarTodosConDirecciones("carlos@nexa.cr");
        assertEquals(1, porCorreo.size());
        assertEquals(11L, porCorreo.get(0).getId());
    }

    @Test
    void planDeTrabajoIncluyePersonalSinCorreo() {
        Usuario sinCorreo = usuarioSinCorreo(10L, "Camila Herrera", "camila.herrera", "123456789", "ROLE_DOCENTE");
        when(usuarioRepository.findActivosByDireccionIdAndRolIn(1L,
                List.of("ROLE_ADMIN", "ROLE_DIRECTOR", "ROLE_DOCENTE"))).thenReturn(List.of(sinCorreo));

        PlanTrabajoService service = new PlanTrabajoService(planTrabajoRepository, miembroPlanTrabajoRepository,
                tareaPlanTrabajoRepository, direccionRepository, usuarioRepository);

        List<Usuario> personal = service.listarPersonalActivo(1L);
        assertEquals(1, personal.size());
        assertEquals("Camila Herrera", personal.get(0).getNombre());
        assertNull(personal.get(0).getEmail());
    }

    private static Usuario usuarioSinCorreo(Long id, String nombre, String handle, String cedula, String rolNombre) {
        Rol r = new Rol();
        r.setNombre(rolNombre);
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre(nombre);
        u.setUsuario(handle);
        u.setCedula(cedula);
        u.setEmail(null);
        u.setPassword("HASH");
        u.setActivo(true);
        u.setRoles(new HashSet<>(Set.of(r)));
        return u;
    }
}
