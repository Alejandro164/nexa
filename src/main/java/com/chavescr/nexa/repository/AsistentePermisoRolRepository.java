package com.chavescr.nexa.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.AsistentePermisoRol;

/** Matriz global de permisos del Chat de Inicio por rol y herramienta. */
public interface AsistentePermisoRolRepository extends JpaRepository<AsistentePermisoRol, Long> {

    /** Toda la matriz, en un orden estable para resolver permisos y pintar la pantalla. */
    List<AsistentePermisoRol> findAllByOrderByHerramientaAscRolAsc();

    /** Solo las filas de los roles reales del usuario autenticado. */
    List<AsistentePermisoRol> findByRolIn(Collection<String> roles);
}
