package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.EstudiantePeriodo;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.EstudiantePeriodoRepository;
import com.chavescr.nexa.repository.PeriodoAcademicoRepository;

@Service
public class EstudiantePeriodoService {

    private final EstudiantePeriodoRepository estudiantePeriodoRepository;
    private final PeriodoAcademicoRepository periodoRepository;
    private final DireccionRepository direccionRepository;

    public EstudiantePeriodoService(EstudiantePeriodoRepository estudiantePeriodoRepository,
            PeriodoAcademicoRepository periodoRepository,
            DireccionRepository direccionRepository) {
        this.estudiantePeriodoRepository = estudiantePeriodoRepository;
        this.periodoRepository = periodoRepository;
        this.direccionRepository = direccionRepository;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Integer> listarAniosConfigurados(Long direccionId) {
        List<Integer> anios = new ArrayList<>();
        for (PeriodoAcademico periodo : periodoRepository.findByDireccionIdOrderByFechaInicioDesc(direccionId)) {
            if (periodo.getAnio() != null && !anios.contains(periodo.getAnio())) {
                anios.add(periodo.getAnio());
            }
        }
        anios.sort(Comparator.reverseOrder());
        return anios;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Integer anioActivo(Long direccionId) {
        List<PeriodoAcademico> activos = periodoRepository
                .findByDireccionIdAndActivoTrueOrderByFechaInicioDesc(direccionId);
        if (activos.isEmpty()) {
            return null;
        }
        LocalDate hoy = LocalDate.now();
        for (PeriodoAcademico periodo : activos) {
            if (periodo.getAnio() != null && periodo.contiene(hoy)) {
                return periodo.getAnio();
            }
        }
        for (PeriodoAcademico periodo : activos) {
            if (periodo.getAnio() != null) {
                return periodo.getAnio();
            }
        }
        return null;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean existeAnioConfigurado(Long direccionId, int anio) {
        return listarAniosConfigurados(direccionId).contains(anio);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, List<Integer>> aniosPorEstudiante(Long direccionId) {
        Map<Long, List<Integer>> mapa = new HashMap<>();
        for (EstudiantePeriodo relacion : estudiantePeriodoRepository.findByDireccionId(direccionId)) {
            if (relacion.getEstudiante() == null || relacion.getEstudiante().getId() == null || relacion.getAnio() == null) {
                continue;
            }
            mapa.computeIfAbsent(relacion.getEstudiante().getId(), id -> new ArrayList<>()).add(relacion.getAnio());
        }
        return mapa;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Integer> aniosDe(Long direccionId, Long estudianteId) {
        return ordenados(aniosDeRelaciones(direccionId, estudianteId));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Integer anioVisible(Long direccionId, Long estudianteId) {
        return visible(aniosDe(direccionId, estudianteId), anioActivo(direccionId));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Integer anioMasReciente(Long direccionId, Long estudianteId) {
        return aniosDe(direccionId, estudianteId).stream().max(Integer::compareTo).orElse(null);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public String texto(Long direccionId, Long estudianteId) {
        return texto(aniosDe(direccionId, estudianteId));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, String> textos(Long direccionId) {
        Map<Long, String> textos = new LinkedHashMap<>();
        aniosPorEstudiante(direccionId).forEach((id, anios) -> {
            String valor = texto(anios);
            if (valor != null) {
                textos.put(id, valor);
            }
        });
        return textos;
    }

    public String texto(List<Integer> anios) {
        List<Integer> ordenados = ordenadosAsc(anios);
        if (ordenados.isEmpty()) {
            return null;
        }
        if (ordenados.size() == 1) {
            return String.valueOf(ordenados.get(0));
        }
        return "Períodos del " + ordenados.get(0) + " - " + ordenados.get(ordenados.size() - 1);
    }

    @Transactional(rollbackFor = Exception.class)
    public void asociar(Long direccionId, Usuario estudiante, Integer anio) {
        int anioValidado = exigirAnio(direccionId, anio);
        if (estudiante == null || estudiante.getId() == null) {
            throw new IllegalArgumentException("El estudiante no está registrado.");
        }
        if (estudiantePeriodoRepository.existsByDireccionIdAndEstudianteIdAndAnio(
                direccionId, estudiante.getId(), anioValidado)) {
            return;
        }
        guardar(direccionId, estudiante, anioValidado);
    }

    /**
     * Cambia el año que se muestra en la ficha. Los otros años del estudiante se conservan.
     * Si el año elegido ya estaba, se quita solo el que estaba visible.
     */
    @Transactional(rollbackFor = Exception.class)
    public void reemplazarVisible(Long direccionId, Usuario estudiante, Integer anio) {
        int anioValidado = exigirAnio(direccionId, anio);
        if (estudiante == null || estudiante.getId() == null) {
            throw new IllegalArgumentException("El estudiante no está registrado.");
        }
        List<EstudiantePeriodo> actuales = estudiantePeriodoRepository
                .findByDireccionIdAndEstudianteId(direccionId, estudiante.getId());
        Integer visible = visible(anios(actuales), anioActivo(direccionId));
        if (visible != null && visible.equals(anioValidado)) {
            return;
        }
        EstudiantePeriodo destino = null;
        EstudiantePeriodo origen = null;
        for (EstudiantePeriodo relacion : actuales) {
            if (Objects.equals(relacion.getAnio(), anioValidado)) {
                destino = relacion;
            }
            if (visible != null && visible.equals(relacion.getAnio())) {
                origen = relacion;
            }
        }
        if (destino != null) {
            if (origen != null && !origen.getId().equals(destino.getId())) {
                estudiantePeriodoRepository.delete(origen);
            }
            return;
        }
        if (origen != null) {
            origen.setAnio(anioValidado);
            estudiantePeriodoRepository.save(origen);
            return;
        }
        guardar(direccionId, estudiante, anioValidado);
    }

    private void guardar(Long direccionId, Usuario estudiante, int anio) {
        Direccion direccion = direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
        EstudiantePeriodo relacion = new EstudiantePeriodo();
        relacion.setDireccion(direccion);
        relacion.setEstudiante(estudiante);
        relacion.setAnio(anio);
        estudiantePeriodoRepository.save(relacion);
    }

    private int exigirAnio(Long direccionId, Integer anio) {
        if (anio == null) {
            Integer activo = anioActivo(direccionId);
            if (activo == null) {
                throw new IllegalArgumentException(
                        "No hay un período académico activo. Actívalo en Configuración académica antes de registrar el estudiante.");
            }
            return activo;
        }
        if (!listarAniosConfigurados(direccionId).contains(anio)) {
            throw new IllegalArgumentException(
                    "Ese año no está registrado en los períodos de Configuración académica.");
        }
        return anio;
    }

    private List<Integer> aniosDeRelaciones(Long direccionId, Long estudianteId) {
        return anios(estudiantePeriodoRepository.findByDireccionIdAndEstudianteId(direccionId, estudianteId));
    }

    private static List<Integer> anios(List<EstudiantePeriodo> relaciones) {
        List<Integer> anios = new ArrayList<>();
        if (relaciones == null) {
            return anios;
        }
        for (EstudiantePeriodo relacion : relaciones) {
            if (relacion.getAnio() != null && !anios.contains(relacion.getAnio())) {
                anios.add(relacion.getAnio());
            }
        }
        return anios;
    }

    private static List<Integer> ordenadosAsc(List<Integer> anios) {
        List<Integer> copia = new ArrayList<>();
        if (anios != null) {
            for (Integer anio : anios) {
                if (anio != null && !copia.contains(anio)) {
                    copia.add(anio);
                }
            }
        }
        copia.sort(Comparator.naturalOrder());
        return copia;
    }

    private static List<Integer> ordenados(List<Integer> anios) {
        List<Integer> copia = new ArrayList<>();
        if (anios != null) {
            for (Integer anio : anios) {
                if (anio != null && !copia.contains(anio)) {
                    copia.add(anio);
                }
            }
        }
        copia.sort(Comparator.reverseOrder());
        return copia;
    }

    private static Integer visible(List<Integer> anios, Integer anioActivo) {
        if (anios == null || anios.isEmpty()) {
            return anioActivo;
        }
        if (anioActivo != null && anios.contains(anioActivo)) {
            return anioActivo;
        }
        return anios.stream().max(Integer::compareTo).orElse(anioActivo);
    }
}
