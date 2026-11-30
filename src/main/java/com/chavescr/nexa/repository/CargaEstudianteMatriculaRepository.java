package com.chavescr.nexa.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.CargaEstudianteMatricula;

@Repository
public interface CargaEstudianteMatriculaRepository extends JpaRepository<CargaEstudianteMatricula, Long> {

    List<CargaEstudianteMatricula> findByCargaIdOrderByIdAsc(Long cargaId);

    @Query("SELECT l.carga.id, COUNT(l.id) FROM CargaEstudianteMatricula l, MatriculaEstudiante m "
            + "WHERE l.matriculaId = m.id AND l.carga.id IN :ids "
            + "AND m.estado = com.chavescr.nexa.entity.EstadoMatricula.BORRADOR "
            + "AND (m.borradorPrematricula IS NULL OR m.borradorPrematricula = false) "
            + "GROUP BY l.carga.id")
    List<Object[]> contarBorradoresVigentes(@Param("ids") Collection<Long> ids);
}
