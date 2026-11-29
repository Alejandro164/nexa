package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.EstudiantePeriodo;

public interface EstudiantePeriodoRepository extends JpaRepository<EstudiantePeriodo, Long> {

    List<EstudiantePeriodo> findByDireccionId(Long direccionId);

    List<EstudiantePeriodo> findByDireccionIdAndEstudianteId(Long direccionId, Long estudianteId);

    boolean existsByDireccionIdAndEstudianteIdAndAnio(Long direccionId, Long estudianteId, Integer anio);
}
