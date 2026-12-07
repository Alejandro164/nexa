package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.chavescr.nexa.entity.AsistenteMensaje;

/** Mensajes persistidos del Chat de Inicio. */
public interface AsistenteMensajeRepository extends JpaRepository<AsistenteMensaje, Long> {

    List<AsistenteMensaje> findByConversacionIdOrderByIdAsc(Long conversacionId);

    @Query("""
            SELECT m FROM AsistenteMensaje m
            JOIN FETCH m.conversacion c
            WHERE c.usuarioId = :usuarioId
              AND c.direccionId = :direccionId
            ORDER BY m.id DESC
            """)
    List<AsistenteMensaje> findRecientes(@Param("usuarioId") Long usuarioId,
            @Param("direccionId") Long direccionId, Pageable pageable);

    @Query("""
            SELECT m FROM AsistenteMensaje m
            JOIN FETCH m.conversacion c
            WHERE c.usuarioId = :usuarioId
              AND c.direccionId = :direccionId
              AND m.id < :antesDeId
            ORDER BY m.id DESC
            """)
    List<AsistenteMensaje> findAnteriores(@Param("usuarioId") Long usuarioId,
            @Param("direccionId") Long direccionId,
            @Param("antesDeId") Long antesDeId, Pageable pageable);
}
