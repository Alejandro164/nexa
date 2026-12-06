package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.NubePermisoRol;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.NubePermisoRolRepository;

@ExtendWith(MockitoExtension.class)
class NubePermisoServiceTest {

    @Mock
    private NubePermisoRolRepository repository;
    @Mock
    private DireccionRepository direccionRepository;

    private NubePermisoService service;

    @BeforeEach
    void preparar() {
        service = new NubePermisoService(repository, direccionRepository);
    }

    @Test
    void porDefectoSoloAdminYDirectorTienenAcceso() {
        when(repository.findByDireccionId(1L)).thenReturn(List.of());

        assertEquals(PermisosEfectivosNube.todos(), service.efectivos(1L, List.of("ROLE_ADMIN")));
        assertEquals(PermisosEfectivosNube.todos(), service.efectivos(1L, List.of("ROLE_DIRECTOR")));
        assertEquals(PermisosEfectivosNube.ninguno(), service.efectivos(1L, List.of("ROLE_DOCENTE")));
        assertEquals(PermisosEfectivosNube.ninguno(), service.efectivos(1L, List.of("ROLE_ESTUDIANTE")));
        assertEquals(PermisosEfectivosNube.ninguno(), service.efectivos(1L, List.of("ROLE_PADRE")));
    }

    @Test
    void cualquierPermisoAvanzadoImplicaVer() {
        PermisosEfectivosNube normalizado = new PermisosEfectivosNube(false, false, true, false, false, false)
                .normalizar();
        assertTrue(normalizado.ver());
        assertTrue(normalizado.subir());
        assertFalse(normalizado.verTodos());
    }

    @Test
    void directorSinAdminNoPuedeDesactivarSuPropioAccesoBase() {
        Direccion dir = new Direccion();
        dir.setId(1L);
        when(direccionRepository.findById(1L)).thenReturn(Optional.of(dir));
        when(repository.findByDireccionId(1L)).thenReturn(List.of());

        assertThrows(IllegalArgumentException.class, () -> service.guardarMatriz(
                1L, Map.of("ROLE_DIRECTOR", PermisosEfectivosNube.ninguno()), false));
    }

    @Test
    void guardarMatrizPersisteRolesYNormalizaDependencias() {
        Direccion dir = new Direccion();
        dir.setId(1L);
        when(direccionRepository.findById(1L)).thenReturn(Optional.of(dir));
        when(repository.findByDireccionId(1L)).thenReturn(List.of());

        service.guardarMatriz(1L, Map.of(
                "ROLE_DIRECTOR", PermisosEfectivosNube.todos(),
                "ROLE_ESTUDIANTE", new PermisosEfectivosNube(false, false, false, false, false, false),
                "ROLE_DOCENTE", new PermisosEfectivosNube(false, false, true, false, false, false)), true);

        ArgumentCaptor<NubePermisoRol> captor = ArgumentCaptor.forClass(NubePermisoRol.class);
        verify(repository, atLeastOnce()).save(captor.capture());
        NubePermisoRol docente = captor.getAllValues().stream()
                .filter(f -> "ROLE_DOCENTE".equals(f.getRol()))
                .findFirst()
                .orElseThrow();
        assertTrue(docente.isPuedeVer());
        assertTrue(docente.isPuedeSubir());
        assertFalse(docente.isPuedeEliminar());
    }
}
