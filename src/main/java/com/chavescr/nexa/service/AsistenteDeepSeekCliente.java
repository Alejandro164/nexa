package com.chavescr.nexa.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.exception.AsistenteApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
            return construirRespuesta(arbol, arbol.path("usage"));
        } catch (AsistenteApiException e) {
            throw e;
        } catch (IOException e) {
            throw new AsistenteApiException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AsistenteApiException(e);
        }
    }

    /**
     * Llama a DeepSeek con {@code stream: true} y entrega cada fragmento de texto conforme llega.
     * Reconstruye la misma estructura {@link Respuesta} que {@link #completar(String, Map)} para
     * reutilizar el ciclo de herramientas sin duplicar lógica.
     */
    public Respuesta completarStream(String llave, Map<String, Object> cuerpo, Consumer<String> alFragmento) {
        Map<String, Object> cuerpoStream = new LinkedHashMap<>(cuerpo);
        cuerpoStream.put("stream", true);
        cuerpoStream.put("stream_options", Map.of("include_usage", true));
        try {
            HttpRequest pedido = HttpRequest.newBuilder(URI.create(URL_API))
                    .timeout(TIMEOUT)
                    .header("Authorization", "Bearer " + llave)
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(cuerpoStream)))
                    .build();
            HttpResponse<Stream<String>> respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofLines());
            if (respuesta.statusCode() / 100 != 2) {
                String detalle;
                try (Stream<String> lineas = respuesta.body()) {
                    detalle = lineas.reduce((a, b) -> a + "\n" + b).orElse("");
                }
                throw new AsistenteApiException(respuesta.statusCode(), detalle);
            }

            StringBuilder contenido = new StringBuilder();
            StringBuilder razonamiento = new StringBuilder();
            StringBuilder refusal = new StringBuilder();
            Map<Integer, AcumuladorHerramienta> llamadas = new TreeMap<>();
            String[] finishReason = { "" };
            JsonNode[] ultimoUso = { null };

            try (Stream<String> lineas = respuesta.body()) {
                var iter = lineas.iterator();
                while (iter.hasNext()) {
                    if (Thread.currentThread().isInterrupted()) {
                        break;
                    }
                    String linea = iter.next();
                    if (linea == null || !linea.startsWith("data:")) {
                        continue;
                    }
                    String datos = linea.substring(5).trim();
                    if (datos.isEmpty()) {
                        continue;
                    }
                    if ("[DONE]".equals(datos)) {
                        break;
                    }
                    JsonNode evento = JSON.readTree(datos);
                    JsonNode uso = evento.path("usage");
                    if (!uso.isMissingNode() && !uso.isNull()) {
                        ultimoUso[0] = uso;
                    }
                    JsonNode eleccion = evento.path("choices").path(0);
                    if (eleccion.isMissingNode() || eleccion.isNull()) {
                        continue;
                    }
                    if (eleccion.hasNonNull("finish_reason")) {
                        finishReason[0] = eleccion.path("finish_reason").asText("");
                    }
                    JsonNode delta = eleccion.path("delta");
                    if (delta.isMissingNode() || delta.isNull()) {
                        continue;
                    }
                    JsonNode deltaTools = delta.path("tool_calls");
                    if (deltaTools.isArray()) {
                        for (JsonNode tc : deltaTools) {
                            int idx = tc.path("index").asInt(0);
                            AcumuladorHerramienta acc = llamadas.computeIfAbsent(idx, k -> new AcumuladorHerramienta());
                            if (tc.hasNonNull("id")) {
                                acc.id += tc.path("id").asText("");
                            }
                            if (tc.hasNonNull("type")) {
                                acc.tipo = tc.path("type").asText("function");
                            }
                            JsonNode fn = tc.path("function");
                            if (!fn.isMissingNode() && !fn.isNull()) {
                                if (fn.hasNonNull("name")) {
                                    acc.nombre += fn.path("name").asText("");
                                }
                                if (fn.hasNonNull("arguments")) {
                                    acc.argumentos.append(fn.path("arguments").asText(""));
                                }
                            }
                        }
                    }
                    if (delta.hasNonNull("reasoning_content")) {
                        razonamiento.append(delta.path("reasoning_content").asText(""));
                    }
                    if (delta.hasNonNull("refusal")) {
                        refusal.append(delta.path("refusal").asText(""));
                    }
                    if (delta.hasNonNull("content")) {
                        String trozo = delta.path("content").asText("");
                        if (!trozo.isEmpty()) {
                            contenido.append(trozo);
                            if (llamadas.isEmpty() && alFragmento != null) {
                                alFragmento.accept(trozo);
                            }
                        }
                    }
                }
            }

            ObjectNode mensaje = JSON.createObjectNode();
            mensaje.put("role", "assistant");
            mensaje.put("content", contenido.toString());
            if (!razonamiento.isEmpty()) {
                mensaje.put("reasoning_content", razonamiento.toString());
            }
            if (!refusal.isEmpty()) {
                mensaje.put("refusal", refusal.toString());
            }
            if (!llamadas.isEmpty()) {
                ArrayNode arr = JSON.createArrayNode();
                for (AcumuladorHerramienta acc : llamadas.values()) {
                    ObjectNode tcNode = JSON.createObjectNode();
                    tcNode.put("id", acc.id);
                    tcNode.put("type", acc.tipo);
                    ObjectNode fnNode = JSON.createObjectNode();
                    fnNode.put("name", acc.nombre);
                    fnNode.put("arguments", acc.argumentos.toString());
                    tcNode.set("function", fnNode);
                    arr.add(tcNode);
                }
                mensaje.set("tool_calls", arr);
            }
            ObjectNode eleccionNode = JSON.createObjectNode();
            eleccionNode.put("finish_reason", finishReason[0]);
            eleccionNode.set("message", mensaje);
            ArrayNode choices = JSON.createArrayNode();
            choices.add(eleccionNode);
            ObjectNode arbol = JSON.createObjectNode();
            arbol.set("choices", choices);
            return construirRespuesta(arbol, ultimoUso[0]);
        } catch (AsistenteApiException e) {
            throw e;
        } catch (IOException e) {
            throw new AsistenteApiException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AsistenteApiException(e);
        }
    }

    private static final class AcumuladorHerramienta {
        String id = "";
        String tipo = "function";
        String nombre = "";
        final StringBuilder argumentos = new StringBuilder();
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

    private static Respuesta construirRespuesta(JsonNode cuerpo, JsonNode uso) {
        if (uso == null || uso.isMissingNode() || uso.isNull()) {
            return new Respuesta(cuerpo, 0L, 0L, 0L, 0L, 0L);
        }
        long promptTokens = uso.path("prompt_tokens").asLong(0L);
        long hit = uso.path("prompt_cache_hit_tokens").asLong(0L);
        long miss = uso.hasNonNull("prompt_cache_miss_tokens")
                ? uso.path("prompt_cache_miss_tokens").asLong(0L)
                : Math.max(0L, promptTokens - hit);
        long completion = uso.path("completion_tokens").asLong(0L);
        long reasoning = uso.path("completion_tokens_details").path("reasoning_tokens").asLong(0L);
        long total = uso.hasNonNull("total_tokens")
                ? uso.path("total_tokens").asLong(hit + miss + completion)
                : (hit + miss + completion);
        return new Respuesta(cuerpo, Math.max(0L, hit), Math.max(0L, miss),
                Math.max(0L, completion), Math.max(0L, reasoning), Math.max(0L, total));
    }

    public record Respuesta(JsonNode cuerpo, long cacheHit, long cacheMiss,
            long completionTokens, long reasoningTokens, long totalTokens) {

        public Respuesta(JsonNode cuerpo, long cacheHit, long cacheMiss) {
            this(cuerpo, cacheHit, cacheMiss, 0L, 0L, Math.max(0L, cacheHit) + Math.max(0L, cacheMiss));
        }
    }
}
