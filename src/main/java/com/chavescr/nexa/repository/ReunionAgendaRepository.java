package com.chavescr.nexa.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.chavescr.nexa.entity.ReunionAgenda;

import jakarta.persistence.LockModeType;

public interface ReunionAgendaRepository extends JpaRepository<ReunionAgenda, Long> {

    String PARTICIPANTE = """
            r.direccion.id = :direccionId and (r.solicitante.id = :usuarioId or r.invitado.id = :usuarioId)
            """;

    @Query("""
            select r from ReunionAgenda r
            join fetch r.solicitante join fetch r.invitado join fetch r.estudiante
            where
            """ + PARTICIPANTE + "order by r.inicio, r.id")
    List<ReunionAgenda> listar(Long direccionId, Long usuarioId);

    @Query("select r from ReunionAgenda r where r.id = :id and " + PARTICIPANTE)
    Optional<ReunionAgenda> buscar(Long direccionId, Long usuarioId, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReunionAgenda r where r.id = :id and " + PARTICIPANTE)
    Optional<ReunionAgenda> bloquear(Long direccionId, Long usuarioId, Long id);

    @Query("""
            select r from ReunionAgenda r join fetch r.solicitante join fetch r.invitado
            where r.estado = CONFIRMADA and r.inicio >= :desde and r.inicio < :hasta and
            """ + PARTICIPANTE)
    List<ReunionAgenda> confirmadas(Long direccionId, Long usuarioId, LocalDateTime desde, LocalDateTime hasta);
}
