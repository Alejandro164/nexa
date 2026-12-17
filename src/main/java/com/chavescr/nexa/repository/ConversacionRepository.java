package com.chavescr.nexa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.Conversacion;

import jakarta.persistence.LockModeType;

@Repository
public interface ConversacionRepository extends JpaRepository<Conversacion, Long> {

    /** Hilos con mensajes del participante, de cualquiera de sus direcciones. */
    @Query("SELECT c FROM Conversacion c JOIN FETCH c.usuarioA JOIN FETCH c.usuarioB JOIN FETCH c.direccion "
            + "LEFT JOIN FETCH c.usuarioA.roles LEFT JOIN FETCH c.usuarioB.roles "
            + "WHERE (c.usuarioA.id = :usuarioId OR c.usuarioB.id = :usuarioId) "
            + "AND EXISTS (SELECT 1 FROM Mensaje m WHERE m.conversacion = c) "
            + "ORDER BY c.fechaUltimoMensaje DESC, c.id DESC")
    List<Conversacion> listarDeUsuario(@Param("usuarioId") Long usuarioId);

    @Query("SELECT c FROM Conversacion c JOIN FETCH c.usuarioA JOIN FETCH c.usuarioB JOIN FETCH c.direccion "
            + "WHERE c.id = :id")
    Optional<Conversacion> findByIdConUsuarios(@Param("id") Long id);

    // Serializa los envíos del mismo hilo: un id mayor no debe confirmarse antes que uno menor.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Conversacion c WHERE c.id = :id AND (c.usuarioA.id = :usuario OR c.usuarioB.id = :usuario)")
    Optional<Conversacion> paraEnviar(@Param("id") Long id, @Param("usuario") Long usuario);

    // Una pestaña atrasada no puede retroceder las lecturas ni sobrescribir la fecha del último envío.
    @Modifying
    @Query("""
            UPDATE Conversacion c SET
                c.ultimoLeidoA = CASE WHEN c.usuarioA.id = :usuario THEN :hasta ELSE c.ultimoLeidoA END,
                c.ultimoLeidoB = CASE WHEN c.usuarioB.id = :usuario THEN :hasta ELSE c.ultimoLeidoB END
            WHERE c.id = :id AND ((c.usuarioA.id = :usuario AND c.ultimoLeidoA < :hasta)
                OR (c.usuarioB.id = :usuario AND c.ultimoLeidoB < :hasta))
            """)
    int avanzarLectura(@Param("id") Long id, @Param("usuario") Long usuario, @Param("hasta") Long hasta);

    @Query("SELECT c FROM Conversacion c WHERE c.direccion.id = :direccionId "
            + "AND c.usuarioA.id = :usuarioAId AND c.usuarioB.id = :usuarioBId")
    Optional<Conversacion> buscarPar(@Param("direccionId") Long direccionId, @Param("usuarioAId") Long usuarioAId,
            @Param("usuarioBId") Long usuarioBId);
}
