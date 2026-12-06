package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.FilaPermisoRolNube;
import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.NubePermisoRol;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.NubePermisoRolRepository;

/**
 * Resuelve y persiste los permisos de Nube Nexa por rol dentro de cada dirección.
 * {@code ROLE_ADMIN} conserva acceso total permanente; {@code ROLE_DIRECTOR} arranca con
 * acceso total por defecto y el resto de roles ({@code ROLE_DOCENTE}, {@code ROLE_ESTUDIANTE},
 * {@code ROLE_PADRE}) inician sin acceso hasta que administración o dirección los habilite.
 */
@Service
public class NubePermisoService {

    public static final String ROL_ADMIN = "ROLE_ADMIN";
    public static final String ROL_DIRECTOR = "ROLE_DIRECTOR";
    public static final String ROL_DOCENTE = "ROLE_DOCENTE";
    public static final String ROL_ESTUDIANTE = "ROLE_ESTUDIANTE";
    public static final String ROL_PADRE = "ROLE_PADRE";

    private record DefinicionRol(String rol, String etiqueta, String descripcion, PermisosEfectivosNube defecto) {
    }

    private static final List<DefinicionRol> ROLES_CONFIGURABLES = List.of(
            new DefinicionRol(ROL_DIRECTOR, "Director",
                    "Dirección de la sede educativa", PermisosEfectivosNube.todos()),
            new DefinicionRol(ROL_DOCENTE, "Docente",
                    "Personal docente asignado a la dirección", PermisosEfectivosNube.ninguno()),
            new DefinicionRol(ROL_ESTUDIANTE, "Estudiante",
                    "Estudiantes matriculados en la dirección", PermisosEfectivosNube.ninguno()),
            new DefinicionRol(ROL_PADRE, "Padre / Encargado",
                    "Padres de familia y encargados legales", PermisosEfectivosNube.ninguno()));

    private final NubePermisoRolRepository repository;
    private final DireccionRepository direccionRepository;

    public NubePermisoService(NubePermisoRolRepository repository, DireccionRepository direccionRepository) {
        this.repository = repository;
        this.direccionRepository = direccionRepository;
    }

    /** Permisos efectivos del usuario en la dirección activa según sus roles reales. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PermisosEfectivosNube efectivos(Long direccionId, Collection<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return PermisosEfectivosNube.ninguno();
        }
        if (roles.contains(ROL_ADMIN)) {
            return PermisosEfectivosNube.todos();
        }
        if (direccionId == null) {
            return PermisosEfectivosNube.ninguno();
        }
        Map<String, NubePermisoRol> guardados = mapaPorRol(direccionId);
        PermisosEfectivosNube acumulado = PermisosEfectivosNube.ninguno();
        for (DefinicionRol def : ROLES_CONFIGURABLES) {
            if (roles.contains(def.rol())) {
                acumulado = acumulado.unir(permisoDe(def, guardados.get(def.rol())));
            }
        }
        return acumulado;
    }

    /** Permisos efectivos evaluados a partir de la entidad {@link Usuario}. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PermisosEfectivosNube efectivosDeUsuario(Long direccionId, Usuario usuario) {
        if (usuario == null || usuario.getRoles() == null) {
            return PermisosEfectivosNube.ninguno();
        }
        List<String> roles = usuario.getRoles().stream()
                .map(Rol::getNombre)
                .toList();
        return efectivos(direccionId, roles);
    }

    /** Matriz ordenada para pintar la pantalla de Configuración Institucional. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<FilaPermisoRolNube> matriz(Long direccionId, boolean actorEsAdmin) {
        Map<String, NubePermisoRol> guardados = direccionId == null ? Map.of() : mapaPorRol(direccionId);
        List<FilaPermisoRolNube> filas = new ArrayList<>(ROLES_CONFIGURABLES.size());
        for (DefinicionRol def : ROLES_CONFIGURABLES) {
            PermisosEfectivosNube p = permisoDe(def, guardados.get(def.rol()));
            boolean protegerVer = !actorEsAdmin && ROL_DIRECTOR.equals(def.rol());
            filas.add(new FilaPermisoRolNube(
                    def.rol(), def.etiqueta(), def.descripcion(),
                    p.ver(), p.verTodos(), p.subir(), p.modificar(), p.eliminar(), p.compartir(),
                    protegerVer));
        }
        return filas;
    }

    /**
     * Guarda la matriz completa de permisos de Nube Nexa para la dirección indicada.
     * Si quien guarda es Director sin {@code ROLE_ADMIN}, se protege su propio acceso base
     * ({@code ver}) para evitar bloqueos accidentales.
     */
    @Transactional(rollbackFor = Exception.class)
    public void guardarMatriz(Long direccionId, Map<String, PermisosEfectivosNube> solicitados, boolean actorEsAdmin) {
        if (direccionId == null) {
            throw new IllegalArgumentException("Debe seleccionar una dirección.");
        }
        Direccion direccion = direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada."));
        Map<String, NubePermisoRol> existentes = mapaPorRol(direccionId);

        for (DefinicionRol def : ROLES_CONFIGURABLES) {
            PermisosEfectivosNube crudo = solicitados == null ? null : solicitados.get(def.rol());
            PermisosEfectivosNube limpio = (crudo == null ? PermisosEfectivosNube.ninguno() : crudo).normalizar();
            if (!actorEsAdmin && ROL_DIRECTOR.equals(def.rol()) && !limpio.ver()) {
                throw new IllegalArgumentException(
                        "No puedes desactivar el acceso de Director a Nube Nexa desde una cuenta de Director.");
            }
            NubePermisoRol fila = existentes.getOrDefault(def.rol(), new NubePermisoRol());
            fila.setDireccion(direccion);
            fila.setRol(def.rol());
            fila.setPuedeVer(limpio.ver());
            fila.setPuedeVerTodos(limpio.verTodos());
            fila.setPuedeSubir(limpio.subir());
            fila.setPuedeModificar(limpio.modificar());
            fila.setPuedeEliminar(limpio.eliminar());
            fila.setPuedeCompartir(limpio.compartir());
            repository.save(fila);
        }
    }

    public static List<String> rolesConfigurables() {
        return ROLES_CONFIGURABLES.stream().map(DefinicionRol::rol).toList();
    }

    private Map<String, NubePermisoRol> mapaPorRol(Long direccionId) {
        Map<String, NubePermisoRol> mapa = new HashMap<>();
        for (NubePermisoRol fila : repository.findByDireccionId(direccionId)) {
            mapa.put(fila.getRol(), fila);
        }
        return mapa;
    }

    private static PermisosEfectivosNube permisoDe(DefinicionRol def, NubePermisoRol fila) {
        if (fila == null) {
            return def.defecto();
        }
        return new PermisosEfectivosNube(
                fila.isPuedeVer(),
                fila.isPuedeVerTodos(),
                fila.isPuedeSubir(),
                fila.isPuedeModificar(),
                fila.isPuedeEliminar(),
                fila.isPuedeCompartir()).normalizar();
    }
}
