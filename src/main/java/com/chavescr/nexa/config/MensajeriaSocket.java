package com.chavescr.nexa.config;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.session.SessionDestroyedEvent;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.chavescr.nexa.dto.CambioMensajeria;
import com.chavescr.nexa.service.MensajeriaService;
import com.chavescr.nexa.service.VersionMensajeria;

import jakarta.annotation.PreDestroy;

/** Un canal de avisos por pestaña. Los datos y las escrituras siguen pasando por MVC y Spring Security. */
@Component
public class MensajeriaSocket extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(MensajeriaSocket.class);
    private final Map<Long, Map<String, WebSocketSession>> conexiones = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor salidas = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(512), new ThreadPoolExecutor.CallerRunsPolicy());
    private final ObjectProvider<SessionRepository<?>> sesiones;
    private final VersionMensajeria versiones;
    private final MensajeriaService mensajeria;

    public MensajeriaSocket(ObjectProvider<SessionRepository<?>> sesiones, VersionMensajeria versiones,
            MensajeriaService mensajeria) {
        this.mensajeria = mensajeria;
        this.versiones = versiones;
        this.sesiones = sesiones;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketSession canal = new ConcurrentWebSocketSessionDecorator(session, 5000, 16384);
        canal.setTextMessageSizeLimit(128);
        canal.setBinaryMessageSizeLimit(128);
        canal.getAttributes().put("pong", System.nanoTime());
        conexiones.compute(usuario(canal), (id, canales) -> {
            if (canales == null) canales = new ConcurrentHashMap<>();
            canales.put(canal.getId(), canal);
            return canales;
        });
        // Comparar después del registro cubre los cambios ocurridos desde que se generó el HTML.
        Long usuario = usuario(canal);
        enviar(canal, new TextMessage("LISTO:" + versiones.actual(usuario) + ":" + mensajeria.contarNoLeidos(usuario)));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage mensaje) {
        cerrar(session, CloseStatus.POLICY_VIOLATION);
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage mensaje) {
        session.getAttributes().put("pong", System.nanoTime());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        quitar(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) {
        cerrar(session, CloseStatus.SERVER_ERROR);
    }

    private Long usuario(WebSocketSession canal) {
        return (Long) canal.getAttributes().get("usuario");
    }

    private void quitar(WebSocketSession canal) {
        conexiones.computeIfPresent(usuario(canal), (id, canales) -> {
            canales.remove(canal.getId());
            return canales.isEmpty() ? null : canales;
        });
    }

    @TransactionalEventListener
    public void confirmado(CambioMensajeria cambio) {
        String aviso = cambio.tipo() + ":" + cambio.conversacion() + ":" + cambio.mensaje();
        avisar(cambio.otro(), aviso, cambio.tipo() == CambioMensajeria.Tipo.MENSAJE);
        // Las otras pestañas del lector actualizan el contador, no el estado de lectura de su interlocutor.
        avisar(cambio.actor(), cambio.tipo() == CambioMensajeria.Tipo.LECTURA
                ? "LISTA:" + cambio.conversacion() + ":0" : aviso, cambio.tipo() != CambioMensajeria.Tipo.REACCION);
    }

    private void avisar(Long usuario, String aviso, boolean actualizarContador) {
        // Avanza también cuando no hay pestañas conectadas.
        long version = versiones.avanzar(usuario);
        var canales = conexiones.get(usuario);
        if (canales == null) return;
        salidas.execute(() -> {
            // Una sola consulta por participante, aunque tenga varias pestañas abiertas.
            String total = "";
            if (actualizarContador) {
                try {
                    total = ":" + mensajeria.contarNoLeidos(usuario);
                } catch (RuntimeException ex) {
                    log.warn("No se pudo actualizar el contador de mensajes", ex);
                    canales.values().forEach(canal -> cerrar(canal, CloseStatus.SERVER_ERROR));
                    return;
                }
            }
            TextMessage mensaje = new TextMessage(aviso + ":" + version + total);
            canales.values().forEach(canal -> enviarAviso(canal, mensaje));
        });
    }

    private void enviarAviso(WebSocketSession canal, TextMessage mensaje) {
        try {
            // En producción Spring Session guarda la sesión en Redis. Leerla no prolonga su vigencia.
            var repositorio = sesiones.getIfAvailable();
            if (repositorio != null) {
                var sesion = repositorio.findById((String) canal.getAttributes().get("sesion"));
                if (sesion == null || sesion.isExpired()
                        || !canal.getAttributes().get("direccion").equals(sesion.getAttribute("SESSION_DIRECCION_ID"))) {
                    cerrar(canal, CloseStatus.POLICY_VIOLATION);
                    return;
                }
            }
            enviar(canal, mensaje);
        } catch (RuntimeException ex) {
            log.warn("No se pudo comprobar la sesión de mensajería", ex);
            cerrar(canal, CloseStatus.SERVER_ERROR);
        }
    }

    @EventListener
    public void sesionCerrada(SessionDestroyedEvent evento) {
        conexiones.values().forEach(canales -> canales.values().forEach(canal -> {
            if (evento.getId().equals(canal.getAttributes().get("sesion"))) {
                cerrar(canal, CloseStatus.POLICY_VIOLATION);
            }
        }));
    }

    @Scheduled(fixedDelay = 25000)
    public void mantenerConexiones() {
        conexiones.values().forEach(canales -> canales.values().forEach(canal -> salidas.execute(() -> {
            long ultimo = (long) canal.getAttributes().get("pong");
            if (System.nanoTime() - ultimo > Duration.ofSeconds(75).toNanos()) {
                cerrar(canal, CloseStatus.SESSION_NOT_RELIABLE);
            } else {
                enviar(canal, new PingMessage());
            }
        })));
    }

    private void enviar(WebSocketSession canal, WebSocketMessage<?> mensaje) {
        try {
            if (canal.isOpen()) canal.sendMessage(mensaje);
            else quitar(canal);
        } catch (IOException | RuntimeException ex) {
            cerrar(canal, CloseStatus.SERVER_ERROR);
        }
    }

    private void cerrar(WebSocketSession canal, CloseStatus motivo) {
        quitar(canal);
        try {
            if (canal.isOpen()) canal.close(motivo);
        } catch (IOException ex) {
            log.debug("Se perdió la conexión de mensajería", ex);
        }
    }

    @PreDestroy
    public void detener() {
        salidas.shutdownNow();
        conexiones.values().forEach(canales -> canales.values().forEach(canal -> cerrar(canal, CloseStatus.GOING_AWAY)));
    }
}
