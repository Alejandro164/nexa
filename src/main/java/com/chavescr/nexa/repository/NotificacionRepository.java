package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.Notificacion;

@Repository
public interface NotificacionRepository extends JpaRepository<Notificacion, Long> {

    // Excluye los avisos de chat guardados antes de separar los dos iconos.
    String PENDIENTES_CAMPANA = """
            from Notificacion n
            where n.usuario.id = :usuarioId and n.leida = false
              and (n.enlace is null or n.enlace not like '/comunicacion?c=%')
            """;

    @Query("select n " + PENDIENTES_CAMPANA + " order by n.fecha desc")
    List<Notificacion> pendientesCampana(@Param("usuarioId") Long usuarioId);

    @Query("select coalesce(max(n.id), 0L) " + PENDIENTES_CAMPANA)
    long ultimoAvisoNoLeido(@Param("usuarioId") Long usuarioId);
}
