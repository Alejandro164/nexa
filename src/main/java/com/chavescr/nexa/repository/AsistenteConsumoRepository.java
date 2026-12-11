package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.AsistenteConsumo;

public interface AsistenteConsumoRepository extends JpaRepository<AsistenteConsumo, Long> {

    List<AsistenteConsumo> findAllByOrderByCreadoEnDescIdDesc();

    List<AsistenteConsumo> findByInstitucionIdOrderByCreadoEnDescIdDesc(Long institucionId);

    List<AsistenteConsumo> findByInstitucionIdIsNullOrderByCreadoEnDescIdDesc();
}
