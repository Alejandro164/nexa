package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.DocumentoEstudiante;

public interface DocumentoEstudianteRepository extends JpaRepository<DocumentoEstudiante, Long> {

    List<DocumentoEstudiante> findByMatriculaIdAndDireccionIdOrderByFechaCreacionDesc(
            Long matriculaId, Long direccionId);

    List<DocumentoEstudiante> findByEstudianteIdAndDireccionIdOrderByFechaCreacionDesc(
            Long estudianteId, Long direccionId);

    Optional<DocumentoEstudiante> findByIdAndDireccionId(Long id, Long direccionId);

    long countByMatriculaIdAndDireccionId(Long matriculaId, Long direccionId);

    long countByEstudianteIdAndDireccionId(Long estudianteId, Long direccionId);
}
