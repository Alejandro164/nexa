package com.chavescr.nexa.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.ClassroomAdjunto;

@Repository
public interface ClassroomAdjuntoRepository extends JpaRepository<ClassroomAdjunto, Long> {
    @Query("""
            select a from ClassroomAdjunto a
            left join a.publicacion p left join p.clase c
            left join a.entrega e left join e.publicacion t left join t.clase ce
            where a.id = :id and coalesce(c.direccion.id, ce.direccion.id) = :direccionId
            """)
    Optional<ClassroomAdjunto> findEnDireccion(@Param("id") Long id, @Param("direccionId") Long direccionId);
}
