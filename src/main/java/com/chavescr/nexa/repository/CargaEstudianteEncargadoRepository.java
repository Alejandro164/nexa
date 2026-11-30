package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.CargaEstudianteEncargado;

@Repository
public interface CargaEstudianteEncargadoRepository extends JpaRepository<CargaEstudianteEncargado, Long> {

    List<CargaEstudianteEncargado> findByCargaIdOrderByIdAsc(Long cargaId);
}
