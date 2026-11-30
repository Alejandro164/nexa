package com.chavescr.nexa.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.CargaEstudiantes;

@Repository
public interface CargaEstudiantesRepository extends JpaRepository<CargaEstudiantes, Long> {

    @Query(value = "SELECT c FROM CargaEstudiantes c WHERE c.direccion.id = :direccionId",
            countQuery = "SELECT COUNT(c) FROM CargaEstudiantes c WHERE c.direccion.id = :direccionId")
    Page<CargaEstudiantes> findByDireccionId(@Param("direccionId") Long direccionId, Pageable pageable);
}
