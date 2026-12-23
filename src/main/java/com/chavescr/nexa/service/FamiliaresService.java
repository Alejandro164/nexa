package com.chavescr.nexa.service;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.EstudianteFamiliar;
import com.chavescr.nexa.dto.FilaEncargado;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.FamiliaresRepository;
import com.chavescr.nexa.repository.FamiliaresRepository.Encargado;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
public class FamiliaresService {
    private final FamiliaresRepository familiares;
    private final UsuarioRepository usuarios;

    public FamiliaresService(FamiliaresRepository familiares, UsuarioRepository usuarios) {
        this.familiares = familiares;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Page<FilaEncargado> listar(Long direccionId, String q, int pagina, int tamano) {
        String filtro = normalizar(q);
        Page<Encargado> encargados = familiares.listar(direccionId, filtro, PageRequest.of(pagina - 1, tamano));
        if (pagina > 1 && encargados.isEmpty()) {
            int ultima = Math.max(0, encargados.getTotalPages() - 1);
            encargados = familiares.listar(direccionId, filtro, PageRequest.of(ultima, tamano));
        }
        if (encargados.isEmpty()) {
            return Page.empty(encargados.getPageable());
        }

        List<Long> ids = encargados.stream().map(Encargado::getId).toList();
        var porEncargado = familiares.estudiantesDe(direccionId, ids).stream()
                .collect(Collectors.groupingBy(EstudianteFamiliar::encargadoId));
        // Mantener visibles las coincidencias incluso en filas contraídas.
        if (!filtro.isEmpty()) {
            Comparator<EstudianteFamiliar> coincidenciasPrimero = Comparator.comparing(e ->
                    !normalizar(e.nombre()).contains(filtro) && !normalizar(e.cedula()).contains(filtro));
            porEncargado.values().forEach(lista -> lista.sort(coincidenciasPrimero));
        }
        return encargados.map(p -> new FilaEncargado(p.getId(), p.getNombre(), p.getCedula(),
                p.getEmail(), p.getTelefono(), p.getActivo(), porEncargado.getOrDefault(p.getId(), List.of())));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<EstudianteFamiliar> buscarDisponibles(Long direccionId, Long padreId, String q) {
        String filtro = normalizar(q);
        if (filtro.length() < 2) {
            return List.of();
        }
        return familiares.buscarDisponibles(direccionId, padreId, filtro, PageRequest.of(0, 11));
    }

    private static String normalizar(String valor) {
        if (valor == null) {
            return "";
        }
        return Normalizer.normalize(valor.strip(), Normalizer.Form.NFD)
                .replaceAll("[\\p{M} -]", "").toLowerCase(Locale.ROOT);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cambiarEstudiante(Long direccionId, Long padreId, Long actualId, Long nuevoId) {
        Usuario padre = familiares.bloquearEncargado(direccionId, padreId)
                .orElseThrow(() -> new IllegalArgumentException("Encargado no encontrado en esta dirección."));
        if (actualId == null || nuevoId == null || actualId.equals(nuevoId) || padreId.equals(nuevoId)) {
            throw new IllegalArgumentException("Selecciona otro estudiante para el cambio.");
        }
        var vinculados = familiares.estudiantesDe(direccionId, List.of(padreId));
        if (vinculados.stream().noneMatch(e -> e.id().equals(actualId))) {
            throw new IllegalArgumentException("El vínculo ya no está disponible. Actualiza el directorio.");
        }
        Usuario nuevo = usuarios.findEstudianteActivoConNivel(nuevoId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("El estudiante no está activo en esta dirección."));
        if (vinculados.stream().anyMatch(e -> e.id().equals(nuevoId))) {
            throw new IllegalArgumentException("El estudiante ya está vinculado a este encargado.");
        }
        padre.getEstudiantes().removeIf(e -> e.getId().equals(actualId));
        padre.getEstudiantes().add(nuevo);
    }
}
