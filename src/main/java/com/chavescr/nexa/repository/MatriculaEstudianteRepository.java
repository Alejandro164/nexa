package com.chavescr.nexa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.EstadoMatricula;
import com.chavescr.nexa.entity.MatriculaEstudiante;

@Repository
public interface MatriculaEstudianteRepository extends JpaRepository<MatriculaEstudiante, Long> {

    @Query("SELECT m FROM MatriculaEstudiante m LEFT JOIN FETCH m.nivelAcademico LEFT JOIN FETCH m.estudiante "
            + "WHERE m.direccion.id = :direccionId AND m.estado = :estado "
            + "ORDER BY m.nombre ASC")
    List<MatriculaEstudiante> findAllByDireccionIdAndEstado(@Param("direccionId") Long direccionId,
            @Param("estado") EstadoMatricula estado);

    @Query("SELECT m FROM MatriculaEstudiante m LEFT JOIN FETCH m.nivelAcademico LEFT JOIN FETCH m.estudiante "
            + "WHERE m.id = :id AND m.direccion.id = :direccionId")
    Optional<MatriculaEstudiante> findByIdAndDireccionId(@Param("id") Long id,
            @Param("direccionId") Long direccionId);

    @Query("SELECT m FROM MatriculaEstudiante m LEFT JOIN FETCH m.nivelAcademico LEFT JOIN FETCH m.estudiante "
            + "WHERE m.direccion.id = :direccionId AND m.estado IN :estados "
            + "ORDER BY m.nombre ASC")
    List<MatriculaEstudiante> findAllByDireccionIdAndEstadoIn(@Param("direccionId") Long direccionId,
            @Param("estados") Collection<EstadoMatricula> estados);

    @Query("SELECT m FROM MatriculaEstudiante m LEFT JOIN FETCH m.nivelAcademico "
            + "WHERE m.estudiante.id = :estudianteId AND m.direccion.id = :direccionId "
            + "AND m.estado = :estado "
            + "ORDER BY m.anioMatricula DESC, m.fechaActualizacion DESC")
    List<MatriculaEstudiante> findHistorialPorEstudianteYDireccion(
            @Param("estudianteId") Long estudianteId,
            @Param("direccionId") Long direccionId,
            @Param("estado") EstadoMatricula estado);

    boolean existsByDireccionIdAndEstudianteIdAndAnioMatriculaAndEstado(
            Long direccionId, Long estudianteId, Integer anioMatricula, EstadoMatricula estado);

    long countByDireccionId(Long direccionId);

    @Query("SELECT COUNT(m) FROM MatriculaEstudiante m JOIN m.padres p WHERE p.id = :padreId")
    long contarPorPadreId(@Param("padreId") Long padreId);
}
