package com.chavescr.nexa.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.ClassroomPublicacion;
import com.chavescr.nexa.entity.TipoPublicacion;
import com.chavescr.nexa.entity.Usuario;

@Repository
public interface ClassroomPublicacionRepository extends JpaRepository<ClassroomPublicacion, Long> {

    @EntityGraph(attributePaths = { "autor" })
    @Query("""
            select p from ClassroomPublicacion p
            where p.clase.id = :claseId and (:id = 0 or p.fechaCreacion < :fecha
                or (p.fechaCreacion = :fecha and p.id < :id))
            order by p.fechaCreacion desc, p.id desc
            """)
    Slice<ClassroomPublicacion> masRecientes(@Param("claseId") Long claseId, @Param("fecha") LocalDateTime fecha,
            @Param("id") long id, Pageable pagina);

    @EntityGraph(attributePaths = { "autor" })
    @Query("""
            select p from ClassroomPublicacion p
            where p.clase.id = :claseId and (:id = 0 or p.fechaCreacion > :fecha
                or (p.fechaCreacion = :fecha and p.id > :id))
            order by p.fechaCreacion asc, p.id asc
            """)
    Slice<ClassroomPublicacion> masAntiguas(@Param("claseId") Long claseId, @Param("fecha") LocalDateTime fecha,
            @Param("id") long id, Pageable pagina);

    @EntityGraph(attributePaths = { "autor" })
    @Query("""
            select p from ClassroomPublicacion p
            where p.clase.id = :claseId and (:id = 0 or size(p.meGusta) < :cantidad
                or (size(p.meGusta) = :cantidad and (p.fechaCreacion < :fecha
                    or (p.fechaCreacion = :fecha and p.id < :id))))
            order by size(p.meGusta) desc, p.fechaCreacion desc, p.id desc
            """)
    Slice<ClassroomPublicacion> masReacciones(@Param("claseId") Long claseId, @Param("fecha") LocalDateTime fecha,
            @Param("id") long id, @Param("cantidad") int cantidad, Pageable pagina);

    interface ResumenAnuncio {
        Long getId();
        int getComentarios();
        int getCantidad();
        boolean getMarcado();
    }

    @Query("""
            select p.id as id, size(p.comentarios) as comentarios, size(p.meGusta) as cantidad,
                   case when :usuario member of p.meGusta then true else false end as marcado
            from ClassroomPublicacion p where p.clase.id = :claseId and p.id in :ids
            """)
    List<ResumenAnuncio> resumenAnuncios(@Param("claseId") Long claseId, @Param("ids") List<Long> ids,
            @Param("usuario") Usuario usuario);

    @Modifying
    @Query(value = """
            INSERT INTO classroom_me_gusta (publicacion_id, usuario_id)
            VALUES (:publicacionId, :usuarioId) ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void agregarMeGusta(@Param("publicacionId") Long publicacionId, @Param("usuarioId") Long usuarioId);

    @Modifying
    @Query(value = "DELETE FROM classroom_me_gusta WHERE publicacion_id = :publicacionId AND usuario_id = :usuarioId",
            nativeQuery = true)
    void quitarMeGusta(@Param("publicacionId") Long publicacionId, @Param("usuarioId") Long usuarioId);

    // Tablón: todo lo publicado en la clase, más reciente primero
    @EntityGraph(attributePaths = { "autor" })
    List<ClassroomPublicacion> findByClaseIdOrderByFechaCreacionDesc(Long claseId);

    @EntityGraph(attributePaths = { "autor" })
    List<ClassroomPublicacion> findByClaseIdAndTipoOrderByFechaCreacionDesc(Long claseId, TipoPublicacion tipo);

    Optional<ClassroomPublicacion> findByIdAndClaseId(Long id, Long claseId);

    // Próximas entregas (tarjetas de clase del estudiante)
    List<ClassroomPublicacion> findByClaseIdAndTipoAndFechaEntregaAfterOrderByFechaEntregaAsc(Long claseId,
            TipoPublicacion tipo, LocalDateTime desde);
}
