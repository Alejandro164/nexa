package com.chavescr.nexa.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.MiembroPlanTrabajo;

public interface MiembroPlanTrabajoRepository extends JpaRepository<MiembroPlanTrabajo, Long> {

    boolean existsByPlanTrabajoIdAndUsuarioId(Long planTrabajoId, Long usuarioId);
}
