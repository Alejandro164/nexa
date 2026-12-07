package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.NubeNodoAcceso;

@Repository
public interface NubeNodoAccesoRepository extends JpaRepository<NubeNodoAcceso, Long> {

    Optional<NubeNodoAcceso> findByNodoIdAndUsuarioId(Long nodoId, Long usuarioId);

    boolean existsByNodoIdAndUsuarioId(Long nodoId, Long usuarioId);

    void deleteByNodoId(Long nodoId);

    @Query("""
            SELECT a FROM NubeNodoAcceso a
            JOIN FETCH a.nodo n
            LEFT JOIN FETCH a.compartidoPor
            JOIN FETCH a.usuario
            WHERE a.usuario.id = :usuarioId
              AND n.direccion.id = :direccionId
              AND n.fechaEliminacion IS NULL
            ORDER BY a.fechaCompartido DESC
            """)
    List<NubeNodoAcceso> findCompartidosConmigo(@Param("direccionId") Long direccionId,
            @Param("usuarioId") Long usuarioId);

    @Query("""
            SELECT a FROM NubeNodoAcceso a
            JOIN FETCH a.usuario
            LEFT JOIN FETCH a.compartidoPor
            JOIN FETCH a.nodo n
            WHERE n.id = :nodoId
              AND n.direccion.id = :direccionId
            ORDER BY a.fechaCompartido DESC
            """)
    List<NubeNodoAcceso> findPorNodo(@Param("nodoId") Long nodoId, @Param("direccionId") Long direccionId);
}
