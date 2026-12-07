package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.MensajeAsistente;
import com.chavescr.nexa.entity.AsistenteConversacion;
import com.chavescr.nexa.entity.AsistenteMensaje;
import com.chavescr.nexa.repository.AsistenteConversacionRepository;
import com.chavescr.nexa.repository.AsistenteMensajeRepository;

/**
 * Persistencia de conversaciones diarias del Chat de Inicio por usuario y dirección.
 *
 * <p>Cada nuevo día (zona horaria de Costa Rica) crea una conversación separada para acotar el
 * contexto que recibe DeepSeek: solo los mensajes del día actual más un resumen silencioso del
 * día anterior con actividad. Para la pantalla del usuario, expone una vista continua paginada de
 * 10 mensajes anteriores por clic.
 */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class AsistenteHistorialService {

    public static final int TAMANO_PAGINA = 10;
    private static final int MAX_MENSAJES_PARA_RESUMEN = 40;

    private final AsistenteConversacionRepository conversacionRepository;
    private final AsistenteMensajeRepository mensajeRepository;

    public AsistenteHistorialService(AsistenteConversacionRepository conversacionRepository,
            AsistenteMensajeRepository mensajeRepository) {
        this.conversacionRepository = conversacionRepository;
        this.mensajeRepository = mensajeRepository;
    }

    /** Un mensaje persistido junto con su id y fecha de conversación para renderizar separadores. */
    public record MensajePersistido(Long id, LocalDate fechaConversacion, MensajeAsistente mensaje) {
    }

    /** Página de mensajes en orden cronológico ascendente más indicadores de paginación. */
    public record PaginaMensajes(List<MensajePersistido> mensajes, boolean hayMas, Long masAntiguoId) {
        public static PaginaMensajes vacia() {
            return new PaginaMensajes(List.of(), false, null);
        }
    }

    /**
     * Contexto de la conversación de hoy: solo los mensajes de hoy y el resumen del día anterior
     * (o los mensajes del día anterior pendientes de resumir fuera de transacción).
     */
    public record ContextoDia(Long conversacionId, List<MensajeAsistente> historialHoy, String resumenDiaAnterior,
            boolean requiereResumen, List<MensajeAsistente> mensajesDiaAnterior) {
    }

    /**
     * Al abrir el chat en un nuevo día garantiza la conversación diaria y carga los mensajes más
     * recientes (continuos entre días) para pintarlos en un solo scroll.
     */
    @Transactional(rollbackFor = Exception.class)
    public PaginaMensajes cargarPaginaInicial(Long usuarioId, Long direccionId) {
        if (usuarioId == null || direccionId == null) {
            return PaginaMensajes.vacia();
        }
        obtenerOCrearHoy(usuarioId, direccionId);
        List<AsistenteMensaje> filas = mensajeRepository.findRecientes(
                usuarioId, direccionId, PageRequest.of(0, TAMANO_PAGINA + 1));
        return construirPagina(filas);
    }

    /** Carga los 10 mensajes inmediatamente anteriores a {@code antesDeId} para el mismo usuario y dirección. */
    public PaginaMensajes cargarAnteriores(Long usuarioId, Long direccionId, Long antesDeId) {
        if (usuarioId == null || direccionId == null || antesDeId == null || antesDeId <= 0) {
            return PaginaMensajes.vacia();
        }
        List<AsistenteMensaje> filas = mensajeRepository.findAnteriores(
                usuarioId, direccionId, antesDeId, PageRequest.of(0, TAMANO_PAGINA + 1));
        return construirPagina(filas);
    }

    /**
     * Prepara el contexto de hoy antes de consultar a DeepSeek: devuelve solo el historial del día
     * actual y, si es el primer intercambio del día tras un día previo con actividad, entrega los
     * mensajes del día anterior para resumirlos fuera de la transacción.
     */
    @Transactional(rollbackFor = Exception.class)
    public ContextoDia prepararContextoDia(Long usuarioId, Long direccionId) {
        AsistenteConversacion hoy = obtenerOCrearHoy(usuarioId, direccionId);
        List<MensajeAsistente> historialHoy = mapearMensajes(
                mensajeRepository.findByConversacionIdOrderByIdAsc(hoy.getId()));

        if (hoy.isResumenResuelto()) {
            return new ContextoDia(hoy.getId(), historialHoy, hoy.getResumenDiaAnterior(), false, List.of());
        }

        List<MensajeAsistente> mensajesPrevios = mensajesDelDiaAnteriorConActividad(
                usuarioId, direccionId, hoy.getFecha());
        if (mensajesPrevios.isEmpty()) {
            hoy.setResumenResuelto(true);
            hoy.setResumenDiaAnterior(null);
            conversacionRepository.save(hoy);
            return new ContextoDia(hoy.getId(), historialHoy, null, false, List.of());
        }

        return new ContextoDia(hoy.getId(), historialHoy, null, true, mensajesPrevios);
    }

    /** Guarda el resumen silencioso del día anterior en la conversación de hoy. */
    @Transactional(rollbackFor = Exception.class)
    public void guardarResumenDiaAnterior(Long conversacionId, String resumen) {
        if (conversacionId == null) {
            return;
        }
        conversacionRepository.findById(conversacionId).ifPresent(conv -> {
            String limpio = resumen == null ? null : resumen.trim();
            conv.setResumenDiaAnterior(limpio == null || limpio.isEmpty() ? null : limpio);
            conv.setResumenResuelto(true);
            conversacionRepository.save(conv);
        });
    }

    /** Persiste la pregunta del usuario y la respuesta exitosa del asistente en la conversación de hoy. */
    @Transactional(rollbackFor = Exception.class)
    public void registrarIntercambio(Long conversacionId, String preguntaUsuario, MensajeAsistente respuesta) {
        if (conversacionId == null || respuesta == null || respuesta.error()) {
            return;
        }
        AsistenteConversacion conv = conversacionRepository.findById(conversacionId).orElse(null);
        if (conv == null) {
            return;
        }
        LocalDateTime ahora = LocalDateTime.now(DashboardService.ZONA);
        if (preguntaUsuario != null && !preguntaUsuario.isBlank()) {
            AsistenteMensaje msgUsuario = new AsistenteMensaje();
            msgUsuario.setConversacion(conv);
            msgUsuario.setRol(MensajeAsistente.Rol.USUARIO);
            msgUsuario.setTexto(preguntaUsuario.trim());
            msgUsuario.setEsError(false);
            msgUsuario.setConsultaNexa(false);
            msgUsuario.setCreadoEn(ahora);
            mensajeRepository.save(msgUsuario);
        }
        AsistenteMensaje msgAsistente = new AsistenteMensaje();
        msgAsistente.setConversacion(conv);
        msgAsistente.setRol(MensajeAsistente.Rol.ASISTENTE);
        msgAsistente.setTexto(respuesta.texto() == null ? "" : respuesta.texto());
        msgAsistente.setEsError(false);
        msgAsistente.setConsultaNexa(respuesta.consultaNexa());
        msgAsistente.setCreadoEn(respuesta.fecha() != null ? respuesta.fecha() : LocalDateTime.now(DashboardService.ZONA));
        mensajeRepository.save(msgAsistente);

        conv.setActualizadoEn(LocalDateTime.now(DashboardService.ZONA));
        conversacionRepository.save(conv);
    }

    private AsistenteConversacion obtenerOCrearHoy(Long usuarioId, Long direccionId) {
        LocalDate hoy = LocalDate.now(DashboardService.ZONA);
        return conversacionRepository.findByUsuarioIdAndDireccionIdAndFecha(usuarioId, direccionId, hoy)
                .orElseGet(() -> crearHoySeguro(usuarioId, direccionId, hoy));
    }

    private AsistenteConversacion crearHoySeguro(Long usuarioId, Long direccionId, LocalDate hoy) {
        try {
            AsistenteConversacion nueva = new AsistenteConversacion();
            nueva.setUsuarioId(usuarioId);
            nueva.setDireccionId(direccionId);
            nueva.setFecha(hoy);
            nueva.setResumenResuelto(false);
            return conversacionRepository.saveAndFlush(nueva);
        } catch (DataIntegrityViolationException duplicada) {
            return conversacionRepository.findByUsuarioIdAndDireccionIdAndFecha(usuarioId, direccionId, hoy)
                    .orElseThrow(() -> duplicada);
        }
    }

    private List<MensajeAsistente> mensajesDelDiaAnteriorConActividad(
            Long usuarioId, Long direccionId, LocalDate hoy) {
        List<AsistenteConversacion> anteriores = conversacionRepository
                .findByUsuarioIdAndDireccionIdAndFechaBeforeOrderByFechaDesc(usuarioId, direccionId, hoy);
        for (AsistenteConversacion previa : anteriores) {
            List<MensajeAsistente> validos = mapearMensajes(
                    mensajeRepository.findByConversacionIdOrderByIdAsc(previa.getId()))
                    .stream()
                    .filter(m -> !m.error() && m.texto() != null && !m.texto().isBlank())
                    .toList();
            if (!validos.isEmpty()) {
                return validos.size() > MAX_MENSAJES_PARA_RESUMEN
                        ? validos.subList(validos.size() - MAX_MENSAJES_PARA_RESUMEN, validos.size())
                        : validos;
            }
        }
        return List.of();
    }

    private static PaginaMensajes construirPagina(List<AsistenteMensaje> filasDesc) {
        if (filasDesc == null || filasDesc.isEmpty()) {
            return PaginaMensajes.vacia();
        }
        boolean hayMas = filasDesc.size() > TAMANO_PAGINA;
        List<AsistenteMensaje> recorte = new ArrayList<>(
                hayMas ? filasDesc.subList(0, TAMANO_PAGINA) : filasDesc);
        Collections.reverse(recorte);

        List<MensajePersistido> resultado = new ArrayList<>(recorte.size());
        for (AsistenteMensaje entidad : recorte) {
            LocalDate fechaConv = entidad.getConversacion() != null && entidad.getConversacion().getFecha() != null
                    ? entidad.getConversacion().getFecha()
                    : entidad.getCreadoEn().toLocalDate();
            resultado.add(new MensajePersistido(entidad.getId(), fechaConv, aDto(entidad)));
        }
        Long masAntiguoId = resultado.isEmpty() ? null : resultado.get(0).id();
        return new PaginaMensajes(resultado, hayMas, masAntiguoId);
    }

    private static List<MensajeAsistente> mapearMensajes(List<AsistenteMensaje> entidades) {
        List<MensajeAsistente> lista = new ArrayList<>(entidades.size());
        for (AsistenteMensaje e : entidades) {
            lista.add(aDto(e));
        }
        return lista;
    }

    private static MensajeAsistente aDto(AsistenteMensaje e) {
        return new MensajeAsistente(e.getRol(), e.getTexto(), e.getCreadoEn(), e.isEsError(), e.isConsultaNexa());
    }
}
