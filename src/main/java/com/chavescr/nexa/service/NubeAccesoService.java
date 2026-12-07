package com.chavescr.nexa.service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.NubeNodoAcceso;
import com.chavescr.nexa.entity.NubeNodoAcceso.NivelAcceso;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.NubeNodoAccesoRepository;
import com.chavescr.nexa.repository.NubeNodoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class NubeAccesoService {

    private final NubeNodoAccesoRepository accesos;
    private final NubeNodoRepository nodos;
    private final UsuarioRepository usuarios;
    private final NubePermisoService permisoService;

    public NubeAccesoService(NubeNodoAccesoRepository accesos, NubeNodoRepository nodos,
            UsuarioRepository usuarios, NubePermisoService permisoService) {
        this.accesos = accesos;
        this.nodos = nodos;
        this.usuarios = usuarios;
        this.permisoService = permisoService;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodoAcceso> listarRecibidos(Long direccionId, Long usuarioId) {
        if (direccionId == null || usuarioId == null) {
            return List.of();
        }
        return accesos.findCompartidosConmigo(direccionId, usuarioId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodoAcceso> listarDeNodo(Long nodoId, Long direccionId) {
        if (nodoId == null || direccionId == null) {
            return List.of();
        }
        return accesos.findPorNodo(nodoId, direccionId);
    }

    /**
     * Nivel que aplica al nodo: el propio o el de una carpeta superior no eliminada.
     * Editor gana si hay más de un acceso en la ruta.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Optional<NivelAcceso> nivelEfectivo(Long nodoId, Long usuarioId, Long direccionId) {
        if (nodoId == null || usuarioId == null || direccionId == null) {
            return Optional.empty();
        }
        NubeNodo actual = nodos.findById(nodoId).orElse(null);
        NivelAcceso mejor = null;
        int pasos = 0;
        while (actual != null && pasos++ < 64) {
            if (actual.getDireccion() == null || !direccionId.equals(actual.getDireccion().getId())) {
                return Optional.empty();
            }
            if (actual.getFechaEliminacion() != null) {
                return Optional.empty();
            }
            Optional<NubeNodoAcceso> acceso = accesos.findByNodoIdAndUsuarioId(actual.getId(), usuarioId);
            if (acceso.isPresent()) {
                mejor = masAlto(mejor, acceso.get().getNivel());
            }
            actual = actual.getPadre();
        }
        return Optional.ofNullable(mejor);
    }

    /**
     * Indica si el usuario puede acceder activamente al nodo (sin {@code verTodos}):
     * es propietario o tiene acceso compartido en el nodo o en una carpeta superior,
     * y ningún elemento de la ruta está eliminado ni pertenece a otra dirección.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean tieneAccesoActivo(Long nodoId, Long usuarioId, Long direccionId) {
        if (nodoId == null || usuarioId == null || direccionId == null) {
            return false;
        }
        NubeNodo actual = nodos.findById(nodoId).orElse(null);
        if (actual == null) {
            return false;
        }
        boolean autorizado = false;
        int pasos = 0;
        while (actual != null && pasos++ < 64) {
            if (actual.getDireccion() == null || !direccionId.equals(actual.getDireccion().getId())) {
                return false;
            }
            if (actual.getFechaEliminacion() != null) {
                return false;
            }
            if (!autorizado) {
                boolean esPropio = actual.getPropietario() != null
                        && usuarioId.equals(actual.getPropietario().getId());
                if (esPropio || accesos.existsByNodoIdAndUsuarioId(actual.getId(), usuarioId)) {
                    autorizado = true;
                }
            }
            actual = actual.getPadre();
        }
        return autorizado;
    }

    /**
     * Hay propiedad o acceso compartido en el nodo o en una carpeta superior, aunque el nodo esté en la papelera.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean tieneAccesoEnRuta(Long nodoId, Long usuarioId, Long direccionId) {
        if (nodoId == null || usuarioId == null || direccionId == null) {
            return false;
        }
        NubeNodo actual = nodos.findById(nodoId).orElse(null);
        int pasos = 0;
        while (actual != null && pasos++ < 64) {
            if (actual.getDireccion() == null || !direccionId.equals(actual.getDireccion().getId())) {
                return false;
            }
            boolean esPropio = actual.getPropietario() != null
                    && usuarioId.equals(actual.getPropietario().getId());
            if (esPropio || accesos.existsByNodoIdAndUsuarioId(actual.getId(), usuarioId)) {
                return true;
            }
            actual = actual.getPadre();
        }
        return false;
    }

    /**
     * IDs de usuarios cuyo rol actual en la dirección no tiene activo {@code puedeVer} en Nube Nexa.
     * Se usa en el modal de compartir para advertir que esos usuarios no verán lo compartido
     * hasta que se habilite su rol en Configuración Institucional.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Set<Long> idsSinVerNube(List<Usuario> destinatarios, Long direccionId) {
        Set<Long> sinVer = new HashSet<>();
        if (destinatarios == null || direccionId == null) {
            return sinVer;
        }
        for (Usuario candidato : destinatarios) {
            if (candidato == null || candidato.getId() == null) {
                continue;
            }
            if (!permisoService.efectivosDeUsuario(direccionId, candidato).ver()) {
                sinVer.add(candidato.getId());
            }
        }
        return sinVer;
    }

    /** Quita las carpetas anteriores al primer nodo propio o compartido, para no mostrar nombres ajenos. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<NubeNodo> rutaVisible(List<NubeNodo> ruta, Long usuarioId) {
        if (ruta == null || ruta.isEmpty()) {
            return List.of();
        }
        if (usuarioId == null) {
            return List.of(ruta.get(ruta.size() - 1));
        }
        for (int i = 0; i < ruta.size(); i++) {
            NubeNodo nodo = ruta.get(i);
            if (nodo != null && nodo.getId() != null) {
                boolean esPropio = nodo.getPropietario() != null
                        && usuarioId.equals(nodo.getPropietario().getId());
                if (esPropio || accesos.existsByNodoIdAndUsuarioId(nodo.getId(), usuarioId)) {
                    return List.copyOf(ruta.subList(i, ruta.size()));
                }
            }
        }
        return List.of(ruta.get(ruta.size() - 1));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> destinatarios(Long direccionId, Long actorId) {
        if (direccionId == null) {
            return List.of();
        }
        return usuarios.findActivosByDireccionId(direccionId).stream()
                .filter(usuario -> usuario != null && (actorId == null || !actorId.equals(usuario.getId())))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public int compartir(Long nodoId, List<Long> destinatarioIds, boolean todos, NivelAcceso nivel,
            Long direccionId, Long actorId) {
        if (actorId == null) {
            throw new IllegalArgumentException("Debe iniciar sesión");
        }
        if (nivel == null) {
            throw new IllegalArgumentException("El nivel de acceso no es válido");
        }
        NubeNodo nodo = nodoDeDireccion(nodoId, direccionId);
        if (nodo.getFechaEliminacion() != null) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        Usuario actor = usuarios.findById(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Debe iniciar sesión"));

        List<Usuario> activosDireccion = usuarios.findActivosByDireccionId(direccionId);
        List<Usuario> destinatarios;
        if (todos) {
            destinatarios = activosDireccion.stream()
                    .filter(usuario -> usuario != null && !actorId.equals(usuario.getId()))
                    .toList();
            if (destinatarios.isEmpty()) {
                throw new IllegalArgumentException("No hay otros usuarios activos en esta dirección");
            }
        } else {
            List<Long> ids = destinatarioIds == null ? List.of()
                    : destinatarioIds.stream().filter(Objects::nonNull).distinct().toList();
            if (ids.isEmpty()) {
                throw new IllegalArgumentException("Selecciona al menos una persona");
            }
            Set<Long> permitidos = new HashSet<>();
            for (Usuario u : activosDireccion) {
                permitidos.add(u.getId());
            }
            destinatarios = ids.stream().map(id -> {
                if (id.equals(actorId)) {
                    throw new IllegalArgumentException("No puedes compartirlo contigo mismo");
                }
                if (!permitidos.contains(id)) {
                    throw new IllegalArgumentException("Esa persona no pertenece a esta dirección");
                }
                return usuarios.findById(id)
                        .orElseThrow(() -> new IllegalArgumentException("Esa persona no pertenece a esta dirección"));
            }).toList();
        }

        destinatarios.forEach(destinatario -> guardarAcceso(nodo, actor, destinatario, nivel));
        return destinatarios.size();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Long nodoIdDeAcceso(Long accesoId, Long direccionId) {
        NubeNodoAcceso acceso = accesos.findById(accesoId)
                .orElseThrow(() -> new IllegalArgumentException("Acceso no encontrado"));
        if (acceso.getNodo() == null || acceso.getNodo().getDireccion() == null
                || !direccionId.equals(acceso.getNodo().getDireccion().getId())) {
            throw new IllegalArgumentException("Acceso no encontrado");
        }
        return acceso.getNodo().getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void revocar(Long accesoId, Long direccionId) {
        NubeNodoAcceso acceso = accesos.findById(accesoId)
                .orElseThrow(() -> new IllegalArgumentException("Acceso no encontrado"));
        if (acceso.getNodo() == null || acceso.getNodo().getDireccion() == null
                || !direccionId.equals(acceso.getNodo().getDireccion().getId())) {
            throw new IllegalArgumentException("Acceso no encontrado");
        }
        accesos.delete(acceso);
    }

    private NubeNodoAcceso guardarAcceso(NubeNodo nodo, Usuario actor, Usuario destinatario, NivelAcceso nivel) {
        NubeNodoAcceso acceso = accesos.findByNodoIdAndUsuarioId(nodo.getId(), destinatario.getId())
                .orElseGet(NubeNodoAcceso::new);
        acceso.setNodo(nodo);
        acceso.setUsuario(destinatario);
        acceso.setCompartidoPor(actor);
        acceso.setNivel(nivel);
        if (acceso.getFechaCompartido() == null) {
            acceso.setFechaCompartido(LocalDateTime.now());
        }
        return accesos.save(acceso);
    }

    private NubeNodo nodoDeDireccion(Long nodoId, Long direccionId) {
        NubeNodo nodo = nodos.findById(nodoId)
                .orElseThrow(() -> new IllegalArgumentException("Elemento no encontrado"));
        if (nodo.getDireccion() == null || !direccionId.equals(nodo.getDireccion().getId())) {
            throw new IllegalArgumentException("Elemento no encontrado");
        }
        return nodo;
    }

    private static NivelAcceso masAlto(NivelAcceso actual, NivelAcceso candidato) {
        if (actual == NivelAcceso.EDITOR || candidato == NivelAcceso.EDITOR) {
            return NivelAcceso.EDITOR;
        }
        return candidato != null ? candidato : actual;
    }
}
