package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.TipoNodo;

@Repository
public interface NubeNodoRepository extends JpaRepository<NubeNodo, Long> {

    List<NubeNodo> findByDireccionIdAndPadreIdAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(Long direccionId,
            Long padreId);

    List<NubeNodo> findByDireccionIdAndPadreIsNullAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(Long direccionId);

    List<NubeNodo> findByDireccionIdAndPadreIsNullAndPropietarioIdAndFechaEliminacionIsNullOrderByTipoAscNombreAsc(
            Long direccionId, Long propietarioId);

    boolean existsByDireccionIdAndPadreIsNullAndPropietarioIdAndFechaEliminacionIsNull(
            Long direccionId, Long propietarioId);

    // Carpeta raíz de la dirección con este nombre (ej. Oficios).
    Optional<NubeNodo> findByNombreAndTipoAndDireccionIdAndPadreIsNullAndFechaEliminacionIsNull(
            String nombre, TipoNodo tipo, Long direccionId);

    @Query("""
            SELECT n FROM NubeNodo n LEFT JOIN n.padre p
            WHERE n.direccion.id = :direccionId
              AND n.fechaEliminacion IS NOT NULL
              AND (p IS NULL OR p.fechaEliminacion IS NULL)
            ORDER BY n.fechaEliminacion DESC
            """)
    List<NubeNodo> findRaicesEnPapelera(@Param("direccionId") Long direccionId);

    List<NubeNodo> findTop50ByDireccionIdAndFechaEliminacionIsNullAndUltimoAccesoIsNotNullOrderByUltimoAccesoDesc(
            Long direccionId);

    boolean existsByDireccionIdAndUrlArchivo(Long direccionId, String urlArchivo);

    /** Incluye la papelera: el archivo sigue ocupando espacio hasta el borrado definitivo. */
    @Query("""
            SELECT COALESCE(SUM(n.tamanoBytes), 0)
            FROM NubeNodo n
            WHERE n.direccion.id = :direccionId
              AND n.tipo = com.chavescr.nexa.entity.TipoNodo.ARCHIVO
            """)
    Long sumarTamano(@Param("direccionId") Long direccionId);

    @Query("""
            SELECT n FROM NubeNodo n
            WHERE n.direccion.id = :direccionId
              AND n.fechaEliminacion IS NULL
              AND LOWER(n.nombre) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '\\'
            ORDER BY n.tipo ASC, n.nombre ASC
            """)
    List<NubeNodo> buscarPorNombre(@Param("direccionId") Long direccionId, @Param("q") String q, Pageable pageable);
}
