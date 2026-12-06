package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.chavescr.nexa.dto.ConsultaEnCursoAsistente;
import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.CupoAsistente;
import com.chavescr.nexa.dto.MensajeAsistente;
import com.chavescr.nexa.entity.AsistenteConfiguracion;
import com.chavescr.nexa.exception.AsistenteApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

@ExtendWith(MockitoExtension.class)
class AsistenteServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock
    private AsistenteConfiguracionService configuracion;
    @Mock
    private AsistenteRegistro registro;
    @Mock
    private AsistenteDeepSeekCliente cliente;

    private AsistenteService service;
    private ContextoAsistente ctx;

    @BeforeEach
    void preparar() {
        service = new AsistenteService(configuracion, registro, cliente);
        ctx = new ContextoAsistente(1L, "Liceo Alpha", 2L, "María González", Set.of("ROLE_DIRECTOR"));
    }

    @Test
    void elHistorialAlternaTurnosYDejaFueraLosErrores() {
        List<MensajeAsistente> historial = List.of(
                MensajeAsistente.delUsuario("¿Qué tengo hoy?"),
                MensajeAsistente.delAsistente("Tienes 3 lecciones."),
                MensajeAsistente.delUsuario("¿Y mañana?"),
                MensajeAsistente.deError("El asistente tuvo un problema."),
                MensajeAsistente.delUsuario("¿Y mañana? (otra vez)"),
                MensajeAsistente.delAsistente("Mañana tienes 2."));

        List<Map<String, Object>> mensajes = AsistenteService.mensajesDe(historial);

        assertEquals(List.of("user", "assistant", "user", "assistant"),
                mensajes.stream().map(m -> m.get("role")).toList());
        assertEquals("¿Y mañana? (otra vez)", mensajes.get(2).get("content"));
    }

    @Test
    void elHistorialTerminaEnUnaRespuestaParaQueLaPreguntaNuevaAlterne() {
        List<MensajeAsistente> historial = List.of(
                MensajeAsistente.delUsuario("Hola"),
                MensajeAsistente.delAsistente("Hola, ¿en qué te ayudo?"),
                MensajeAsistente.delUsuario("Pregunta sin respuesta"),
                MensajeAsistente.deError("Falló"));

        List<Map<String, Object>> mensajes = AsistenteService.mensajesDe(historial);

        assertEquals(2, mensajes.size());
        assertEquals("assistant", mensajes.get(1).get("role"));
    }

    @Test
    void elHistorialSeRecortaALosUltimosMensajes() {
        List<MensajeAsistente> historial = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            historial.add(MensajeAsistente.delUsuario("Pregunta " + i));
            historial.add(MensajeAsistente.delAsistente("Respuesta " + i));
        }

        List<Map<String, Object>> mensajes = AsistenteService.mensajesDe(historial);

        assertEquals(AsistenteService.MAX_HISTORIAL, mensajes.size());
        assertEquals("user", mensajes.get(0).get("role"));
        assertEquals("Respuesta 29", mensajes.get(mensajes.size() - 1).get("content"));
    }

    @Test
    void elContextoNombraAlUsuarioSuRolYLaDireccion() {
        String contexto = AsistenteService.contexto(ctx);

        assertTrue(contexto.contains("María González"));
        assertTrue(contexto.contains("director"));
        assertTrue(contexto.contains("Liceo Alpha"));
        assertTrue(contexto.contains("hora de Costa Rica"));
    }

    @Test
    void losErroresDeLaApiSeExplicanAlUsuario() {
        assertTrue(new AsistenteApiException(401, "").mensajeParaUsuario().contains("API key no es válida"));
        assertTrue(new AsistenteApiException(402, "").mensajeParaUsuario().contains("saldo"));
        assertTrue(new AsistenteApiException(429, "").mensajeParaUsuario().contains("muchas consultas"));
        assertTrue(new AsistenteApiException(400, "detalle").mensajeParaUsuario().contains("detalle queda en el log"));
        assertTrue(new AsistenteApiException(503, "").mensajeParaUsuario().contains("tuvo un problema"));
    }

    @Test
    void elTurnoReenviadoLlevaContentVacio() throws Exception {
        ObjectNode turno = AsistenteDeepSeekCliente.turnoConLlamadas(
                JSON.readTree("{\"content\":null,\"tool_calls\":[{\"id\":\"1\"}]}"));

        assertEquals("", turno.get("content").asText());
        assertFalse(turno.get("content").isNull());
    }

    @Test
    void fueraYAccionNoAbrenElCicloYConsumenCupo() throws Exception {
        activar();
        when(cliente.completar(any(), any())).thenReturn(respuesta(clasificador("fuera", "otro")),
                respuesta(clasificador("nexa", "accion")));

        CupoAsistente cupo = new CupoAsistente();
        MensajeAsistente fuera = service.responder(ctx, List.of(), "¿Quién ganó el mundial?", cupo,
                new ConsultaEnCursoAsistente());
        MensajeAsistente accion = service.responder(ctx, List.of(), "Registra la ausencia", cupo,
                new ConsultaEnCursoAsistente());

        assertEquals(AsistenteService.TEXTO_FUERA, fuera.texto());
        assertEquals(AsistenteService.TEXTO_ACCION, accion.texto());
        assertFalse(fuera.consultaNexa());
        assertEquals(2, cupo.tamanio(System.currentTimeMillis(), AsistenteService.VENTANA_CUPO.toMillis()));
        verify(registro, never()).ejecutar(any(), any(), any());
        verify(cliente, times(2)).completar(any(), any());
    }

    @Test
    void unJsonInvalidoNoAbreElCiclo() throws Exception {
        activar();
        when(cliente.completar(any(), any())).thenReturn(respuesta(
                JSON.readTree("{\"choices\":[{\"message\":{\"content\":\"no es json\"}}]}")));

        MensajeAsistente respuesta = service.responder(ctx, List.of(), "hola", new CupoAsistente(),
                new ConsultaEnCursoAsistente());

        assertEquals(AsistenteService.TEXTO_REFORMULAR, respuesta.texto());
        verify(cliente, times(1)).completar(any(), any());
        verify(registro, never()).definiciones(any());
    }

    @Test
    void laRespuestaLlevaPensamientoApagadoYNoPideLaWeb() throws Exception {
        activar();
        when(registro.definiciones(any())).thenReturn(List.of(Map.of("type", "function")));
        when(cliente.completar(any(), any())).thenReturn(
                respuesta(clasificador("nexa", "consulta")),
                respuesta(JSON.readTree("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Hoy hay 2 clases.\"}}]}")));

        MensajeAsistente respuesta = service.responder(ctx, List.of(), "¿Qué tengo hoy?", new CupoAsistente(),
                new ConsultaEnCursoAsistente());

        assertTrue(respuesta.consultaNexa());
        assertEquals("Hoy hay 2 clases.", respuesta.texto());
        ArgumentCaptor<Map<String, Object>> cuerpos = ArgumentCaptor.forClass(Map.class);
        verify(cliente, times(2)).completar(any(), cuerpos.capture());
        Map<String, Object> respuestaCuerpo = cuerpos.getAllValues().get(1);
        assertEquals("disabled", ((Map<?, ?>) respuestaCuerpo.get("thinking")).get("type"));
        assertEquals(0.2, respuestaCuerpo.get("temperature"));
        assertFalse(respuestaCuerpo.toString().contains("deepseek_web_search"));
        assertFalse(respuestaCuerpo.toString().contains("deepseek_read_url"));
        assertFalse(cuerpos.getAllValues().get(0).containsKey("tools"));
    }

    @Test
    void elContentNuloDeUnaHerramientaSeReenviaVacio() throws Exception {
        activar();
        when(registro.definiciones(any())).thenReturn(List.of(Map.of("type", "function")));
        when(registro.ejecutar(any(), any(), any())).thenReturn("{\"ok\":true}");
        when(cliente.completar(any(), any())).thenReturn(
                respuesta(clasificador("nexa", "consulta")),
                respuesta(JSON.readTree("""
                        {"choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[
                          {"id":"call-1","function":{"name":"resumen_de_hoy","arguments":"{}"}}
                        ]}}]}
                        """)),
                respuesta(JSON.readTree("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Listo.\"}}]}")));

        service.responder(ctx, List.of(), "¿Qué tengo hoy?", new CupoAsistente(), new ConsultaEnCursoAsistente());

        ArgumentCaptor<Map<String, Object>> cuerpos = ArgumentCaptor.forClass(Map.class);
        verify(cliente, times(3)).completar(any(), cuerpos.capture());
        List<?> mensajes = (List<?>) cuerpos.getAllValues().get(2).get("messages");
        boolean vacio = mensajes.stream().anyMatch(mensaje -> mensaje instanceof ObjectNode nodo
                && "assistant".equals(nodo.path("role").asText())
                && nodo.path("content").isTextual()
                && nodo.path("content").asText().isEmpty());
        assertTrue(vacio);
    }

    @Test
    void guiaUsaInstruccionesSinHerramientas() throws Exception {
        activar();
        when(cliente.completar(any(), any())).thenReturn(
                respuesta(clasificador("nexa", "guia")),
                respuesta(JSON.readTree("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Ve a [Notas](/notas).\"}}]}")));

        MensajeAsistente respuesta = service.responder(ctx, List.of(), "¿Cómo registro notas?", new CupoAsistente(),
                new ConsultaEnCursoAsistente());

        assertEquals("Ve a [Notas](/notas).", respuesta.texto());
        verify(registro, never()).definiciones(any());
        ArgumentCaptor<Map<String, Object>> cuerpos = ArgumentCaptor.forClass(Map.class);
        verify(cliente, times(2)).completar(any(), cuerpos.capture());
        Map<String, Object> cuerpoGuia = cuerpos.getAllValues().get(1);
        assertFalse(cuerpoGuia.containsKey("tools"));
        List<?> mensajes = (List<?>) cuerpoGuia.get("messages");
        Map<?, ?> sistema = (Map<?, ?>) mensajes.get(0);
        assertEquals(AsistenteService.INSTRUCCIONES_GUIA, sistema.get("content"));
        assertFalse(sistema.get("content").toString().contains("resumen_de_hoy"));
    }

    @Test
    void invocacionDsmlFiltradaEnTextoSeRecuperaYEjecuta() throws Exception {
        activar();
        when(registro.definiciones(any())).thenReturn(List.of(
                Map.of("type", "function", "function", Map.of("name", "resumen_de_hoy"))));
        when(registro.ejecutar(any(), any(), any())).thenReturn("{\"ausencias\":2}");
        String dsmlFiltrado = "<｜｜DSML｜｜ calls>\n<｜｜DSML｜｜ invoke name=\"resumen_de_hoy\">\n\n</｜｜DSML｜｜ invoke>\n</｜｜DSML｜｜ calls>";
        when(cliente.completar(any(), any())).thenReturn(
                respuesta(clasificador("nexa", "consulta")),
                respuesta(JSON.readTree(JSON.writeValueAsString(Map.of(
                        "choices", List.of(Map.of(
                                "finish_reason", "stop",
                                "message", Map.of("content", dsmlFiltrado))))))),
                respuesta(JSON.readTree("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Hoy hay 2 ausencias.\"}}]}")));

        MensajeAsistente respuesta = service.responder(ctx, List.of(), "¿Cómo vamos hoy?", new CupoAsistente(),
                new ConsultaEnCursoAsistente());

        assertEquals("Hoy hay 2 ausencias.", respuesta.texto());
        verify(registro, times(1)).ejecutar("resumen_de_hoy", Map.of(), ctx);
        verify(cliente, times(3)).completar(any(), any());
    }

    @Test
    void limpiarMarkdownEliminaMarcadoresDsmlFiltrados() {
        String conDsml = "Resumen del día.\n<｜｜DSML｜｜ calls>\n<｜｜DSML｜｜ invoke name=\"resumen_de_hoy\">\n</｜｜DSML｜｜ invoke>\n</｜｜DSML｜｜ calls>";
        String truncado = "Resumen parcial <｜DSML｜function_calls><｜DSML｜invoke name=\"agenda\">";

        assertEquals("Resumen del día.", AsistenteService.limpiarMarkdown(conDsml));
        assertEquals("Resumen parcial", AsistenteService.limpiarMarkdown(truncado));
    }

    private void activar() {
        AsistenteConfiguracion config = new AsistenteConfiguracion();
        config.setModelo("deepseek-v4-pro");
        config.setActivo(true);
        config.setApiKeyCifrada("cifrada");
        when(configuracion.estaDisponible()).thenReturn(true);
        when(configuracion.apiKey()).thenReturn("sk-deepseek");
        when(configuracion.obtener()).thenReturn(config);
        when(configuracion.modeloClasificador()).thenReturn("deepseek-flash");
    }

    private static JsonNode clasificador(String ambito, String intencion) throws Exception {
        return JSON.readTree("""
                {"choices":[{"message":{"content":"{\\"ambito\\":\\"%s\\",\\"intencion\\":\\"%s\\"}"}}]}
                """.formatted(ambito, intencion));
    }

    private static AsistenteDeepSeekCliente.Respuesta respuesta(JsonNode cuerpo) {
        return new AsistenteDeepSeekCliente.Respuesta(cuerpo, 1, 2);
    }
}
