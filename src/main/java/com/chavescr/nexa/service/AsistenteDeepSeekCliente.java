package com.chavescr.nexa.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.exception.AsistenteApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Llamadas HTTP a DeepSeek. No conoce roles ni herramientas: arma el pedido que le pasan y traduce el error.
 */
@Service
public class AsistenteDeepSeekCliente {

    static final String URL_API = "https://api.deepseek.com/chat/completions";
    static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final Duration CONEXION = Duration.ofSeconds(15);

    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONEXION).build();

    public Respuesta completar(String llave, Map<String, Object> cuerpo) {
        try {
            HttpRequest pedido = HttpRequest.newBuilder(URI.create(URL_API))
                    .timeout(TIMEOUT)
                    .header("Authorization", "Bearer " + llave)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(cuerpo)))
                    .build();
            HttpResponse<String> respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() / 100 != 2) {
                throw new AsistenteApiException(respuesta.statusCode(), respuesta.body());
            }
            JsonNode arbol = JSON.readTree(respuesta.body());
            JsonNode uso = arbol.path("usage");
            return new Respuesta(arbol, uso.path("prompt_cache_hit_tokens").asLong(0),
                    uso.path("prompt_cache_miss_tokens").asLong(0));
        } catch (AsistenteApiException e) {
            throw e;
        } catch (IOException e) {
            throw new AsistenteApiException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AsistenteApiException(e);
        }
    }

    /** El turno que pidió herramientas. DeepSeek rechaza {@code content} nulo y exige reenviar {@code reasoning_content} si llegó. */
    static ObjectNode turnoConLlamadas(JsonNode mensaje) {
        ObjectNode turno = JSON.createObjectNode();
        turno.put("role", "assistant");
        JsonNode contenido = mensaje.get("content");
        if (contenido == null || contenido.isNull() || contenido.isMissingNode()) {
            turno.put("content", "");
        } else {
            turno.set("content", contenido);
        }
        JsonNode razonamiento = mensaje.get("reasoning_content");
        if (razonamiento != null && !razonamiento.isNull() && !razonamiento.isMissingNode()) {
            turno.set("reasoning_content", razonamiento);
        }
        if (mensaje.get("tool_calls") != null) {
            turno.set("tool_calls", mensaje.get("tool_calls"));
        }
        return turno;
    }

    public record Respuesta(JsonNode cuerpo, long cacheHit, long cacheMiss) {
    }
}
