package com.chavescr.nexa.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.chavescr.nexa.entity.AsistenteConversacion;

/** Conversaciones diarias del Chat de Inicio por usuario y dirección. */
public interface AsistenteConversacionRepository extends JpaRepository<AsistenteConversacion, Long> {

    Optional<AsistenteConversacion> findByUsuarioIdAndDireccionIdAndFecha(
            Long usuarioId, Long direccionId, LocalDate fecha);

    List<AsistenteConversacion> findByUsuarioIdAndDireccionIdAndFechaBeforeOrderByFechaDesc(
            Long usuarioId, Long direccionId, LocalDate fecha);
}
