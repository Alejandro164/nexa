package com.chavescr.nexa.config;

import java.util.Map;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.core.Authentication;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

import com.chavescr.nexa.security.CustomUserDetails;

@Configuration
@EnableWebSocket
@EnableScheduling
public class MensajeriaWebSocketConfig implements WebSocketConfigurer, HandshakeInterceptor {

    private final MensajeriaSocket socket;

    public MensajeriaWebSocketConfig(MensajeriaSocket socket) {
        this.socket = socket;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Se mantiene la comprobación de mismo origen de Spring.
        registry.addHandler(socket, "/comunicacion/ws").addInterceptors(this);
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler handler, Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servlet) || request.getHeaders().getOrigin() == null
                || !(request.getPrincipal() instanceof Authentication auth) || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof CustomUserDetails usuario)) {
            return false;
        }
        var session = servlet.getServletRequest().getSession(false);
        if (session == null || !(session.getAttribute("SESSION_DIRECCION_ID") instanceof Long direccion)) {
            return false;
        }
        attributes.put("usuario", usuario.getId());
        attributes.put("direccion", direccion);
        attributes.put("sesion", session.getId());
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler handler, Exception exception) {
    }
}
