package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.chavescr.nexa.entity.TareaPlanTrabajo;

public interface TareaPlanTrabajoRepository extends JpaRepository<TareaPlanTrabajo, Long> {

    List<TareaPlanTrabajo> findByDireccionIdAndPlanTrabajoIdOrderById(Long direccionId, Long planTrabajoId);

    @Query("""
            select t from TareaPlanTrabajo t
            left join fetch t.planTrabajo p
            left join t.miembro m
            where t.direccion.id = :direccionId
              and ((p.direccion.id = :direccionId and m.planTrabajo = p and m.usuario.id = :usuarioId)
                or (p is null and t.responsableIndependiente.id = :usuarioId))
            order by t.id desc
            """)
    List<TareaPlanTrabajo> asignadas(@Param("direccionId") Long direccionId, @Param("usuarioId") Long usuarioId);

    Optional<TareaPlanTrabajo> findByIdAndDireccionId(Long id, Long direccionId);
}
