package com.chavescr.nexa.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fallo al llamar a DeepSeek. El usuario ve una frase fija; el cuerpo de la API no sale del servidor.
 */
public class AsistenteApiException extends RuntimeException {

    private static final Logger log = LoggerFactory.getLogger(AsistenteApiException.class);

    private final int status;

    public AsistenteApiException(int status, String detalle) {
        super("DeepSeek respondió " + status);
        this.status = status;
        registrar(detalle);
    }

    public AsistenteApiException(Throwable causa) {
        super("Sin conexión con DeepSeek", causa);
        this.status = 0;
        registrar(causa == null ? "" : causa.getMessage());
    }

    public int getStatus() {
        return status;
    }

    private void registrar(String detalle) {
        String texto = detalle == null ? "" : detalle;
        if (texto.length() > 300) {
            texto = texto.substring(0, 300);
        }
        switch (status) {
            case 401, 403 -> log.warn("Asistente: DeepSeek rechazó la llave ({})", status);
            case 402 -> log.warn("Asistente: la cuenta de DeepSeek no tiene saldo ({})", status);
            case 400, 404, 422 -> log.error("Asistente: DeepSeek rechazó el pedido ({}). Detalle: {}", status, texto);
            case 429 -> log.warn("Asistente: DeepSeek limitó las consultas");
            default -> {
                if (status == 0) {
                    log.error("Asistente: sin conexión con DeepSeek: {}", texto);
                } else {
                    log.error("Asistente: error de DeepSeek ({}). Detalle: {}", status, texto);
                }
            }
        }
    }

    /** Frase que ve quien escribe en el chat, según el código HTTP. */
    public String mensajeParaUsuario() {
        return switch (status) {
            case 401, 403 -> "La API key no es válida. Que lo revise quien administra el sistema.";
            case 402 -> "La cuenta de DeepSeek no tiene saldo o llegó a su límite.";
            case 429 -> "Hay muchas consultas. Intentar de nuevo en un momento.";
            case 400, 404, 422 -> "No se pudo procesar la pregunta. El detalle queda en el log.";
            default -> "El asistente tuvo un problema, o no hubo conexión.";
        };
    }
}
