package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.NubePermisoRol;

public interface NubePermisoRolRepository extends JpaRepository<NubePermisoRol, Long> {

    List<NubePermisoRol> findByDireccionId(Long direccionId);

    Optional<NubePermisoRol> findByDireccionIdAndRol(Long direccionId, String rol);
}
