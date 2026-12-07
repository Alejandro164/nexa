package com.chavescr.nexa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.chavescr.nexa.entity.IncidenteConducta;
import com.chavescr.nexa.entity.IncidenteConducta.EstadoIncidente;
import com.chavescr.nexa.entity.IncidenteConducta.TipoIncidente;

public interface IncidenteConductaRepository extends JpaRepository<IncidenteConducta, Long> {

    List<IncidenteConducta> findByDireccionIdAndPeriodoIdAndEstudianteId(
            Long direccionId, Long periodoId, Long estudianteId);

    @Query("""
            SELECT i FROM IncidenteConducta i
            LEFT JOIN FETCH i.registradoPor
            WHERE i.direccion.id = :direccionId
              AND i.periodo.id = :periodoId
              AND i.estudiante.id = :estudianteId
              AND i.tipo = :tipo
            ORDER BY i.fecha DESC, i.id DESC
            """)
    List<IncidenteConducta> findDeEstudianteEnPeriodo(@Param("direccionId") Long direccionId,
            @Param("periodoId") Long periodoId, @Param("estudianteId") Long estudianteId,
            @Param("tipo") TipoIncidente tipo);

    @Query("""
            SELECT i FROM IncidenteConducta i
            LEFT JOIN FETCH i.registradoPor
            WHERE i.direccion.id = :direccionId
              AND i.periodo.id = :periodoId
              AND i.estudiante.id = :estudianteId
              AND i.estado = :estado
            ORDER BY i.fecha DESC, i.id DESC
            """)
    List<IncidenteConducta> findDeEstudianteEnPeriodoPorEstado(@Param("direccionId") Long direccionId,
            @Param("periodoId") Long periodoId, @Param("estudianteId") Long estudianteId,
            @Param("estado") EstadoIncidente estado);

    @Query("SELECT i.estudiante.id, i FROM IncidenteConducta i "
            + "WHERE i.direccion.id = :direccionId AND i.periodo.id = :periodoId "
            + "AND i.estudiante.id IN :estudianteIds")
    List<Object[]> findDeEstudiantes(@Param("direccionId") Long direccionId,
            @Param("periodoId") Long periodoId, @Param("estudianteIds") Collection<Long> estudianteIds);

    @Query("SELECT DISTINCT i FROM IncidenteConducta i "
            + "JOIN FETCH i.estudiante e "
            + "LEFT JOIN FETCH e.nivelAcademico n "
            + "LEFT JOIN FETCH i.registradoPor "
            + "WHERE i.direccion.id = :direccionId AND i.periodo.id = :periodoId "
            + "AND i.tipo = :tipo "
            + "AND (:grado IS NULL OR n.grado = :grado) "
            + "AND (:nivelId IS NULL OR n.id = :nivelId) "
            + "ORDER BY i.fecha DESC, i.id DESC")
    List<IncidenteConducta> findDelPeriodo(@Param("direccionId") Long direccionId,
            @Param("periodoId") Long periodoId, @Param("tipo") TipoIncidente tipo,
            @Param("grado") Integer grado, @Param("nivelId") Long nivelId);

    @Query("SELECT DISTINCT i FROM IncidenteConducta i "
            + "JOIN FETCH i.estudiante e "
            + "JOIN FETCH e.nivelAcademico n "
            + "LEFT JOIN FETCH i.registradoPor "
            + "WHERE i.direccion.id = :direccionId AND i.periodo.id = :periodoId "
            + "AND i.tipo = :tipo AND n.id IN :nivelIds "
            + "AND (:grado IS NULL OR n.grado = :grado) "
            + "AND (:nivelId IS NULL OR n.id = :nivelId) "
            + "ORDER BY i.fecha DESC, i.id DESC")
    List<IncidenteConducta> findDelPeriodoEnNiveles(@Param("direccionId") Long direccionId,
            @Param("periodoId") Long periodoId, @Param("tipo") TipoIncidente tipo,
            @Param("nivelIds") Collection<Long> nivelIds, @Param("grado") Integer grado,
            @Param("nivelId") Long nivelId);

    @Query("SELECT i FROM IncidenteConducta i JOIN FETCH i.estudiante e LEFT JOIN FETCH e.nivelAcademico "
            + "WHERE i.id = :id AND i.direccion.id = :direccionId")
    Optional<IncidenteConducta> findByIdAndDireccionId(@Param("id") Long id,
            @Param("direccionId") Long direccionId);

    @Query("""
            SELECT i.estudiante.id, i.periodo.id, i.tipo, COUNT(i)
            FROM IncidenteConducta i
            WHERE i.direccion.id = :direccionId
              AND i.periodo.id IN :periodoIds
              AND i.estudiante.id IN :estudianteIds
            GROUP BY i.estudiante.id, i.periodo.id, i.tipo
            """)
    List<Object[]> contarPorEstudiantePeriodoYTipo(@Param("direccionId") Long direccionId,
            @Param("periodoIds") Collection<Long> periodoIds,
            @Param("estudianteIds") Collection<Long> estudianteIds);

    @Query("""
            SELECT i.estudiante.id, i.periodo.id, SUM(i.puntosDescontados)
            FROM IncidenteConducta i
            WHERE i.direccion.id = :direccionId
              AND i.periodo.id IN :periodoIds
              AND i.estudiante.id IN :estudianteIds
              AND i.tipo = :tipo
            GROUP BY i.estudiante.id, i.periodo.id
            """)
    List<Object[]> sumarPuntosPorEstudianteYPeriodo(@Param("direccionId") Long direccionId,
            @Param("periodoIds") Collection<Long> periodoIds,
            @Param("estudianteIds") Collection<Long> estudianteIds,
            @Param("tipo") TipoIncidente tipo);

    long countByDireccionIdAndEstadoIn(Long direccionId, Collection<EstadoIncidente> estados);
}
