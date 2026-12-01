package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.chavescr.nexa.entity.DocumentoEstudiante;

public interface DocumentoEstudianteRepository extends JpaRepository<DocumentoEstudiante, Long> {

    List<DocumentoEstudiante> findByMatriculaIdAndDireccionIdOrderByFechaCreacionDesc(
            Long matriculaId, Long direccionId);

    List<DocumentoEstudiante> findByEstudianteIdAndDireccionIdOrderByFechaCreacionDesc(
            Long estudianteId, Long direccionId);

    @Query("SELECT d FROM DocumentoEstudiante d WHERE d.direccion.id = :direccionId "
            + "AND (d.matricula.id = :matriculaId OR d.estudiante.id = :estudianteId) "
            + "ORDER BY d.fechaCreacion DESC")
    List<DocumentoEstudiante> findByMatriculaOrEstudianteAndDireccionId(
            @Param("matriculaId") Long matriculaId,
            @Param("estudianteId") Long estudianteId,
            @Param("direccionId") Long direccionId);

    Optional<DocumentoEstudiante> findByIdAndDireccionId(Long id, Long direccionId);

    long countByMatriculaIdAndDireccionId(Long matriculaId, Long direccionId);

    long countByEstudianteIdAndDireccionId(Long estudianteId, Long direccionId);
}
