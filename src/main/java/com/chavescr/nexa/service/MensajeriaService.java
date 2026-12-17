package com.chavescr.nexa.service;

import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.CambioMensajeria;
import com.chavescr.nexa.dto.CambioMensajeria.Tipo;
import com.chavescr.nexa.dto.MensajeriaVista;
import com.chavescr.nexa.entity.Conversacion;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Mensaje;
import com.chavescr.nexa.entity.MensajeReaccion;
import com.chavescr.nexa.entity.Rol;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.ConversacionRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MensajeReaccionRepository;
import com.chavescr.nexa.repository.MensajeRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

/**
 * Mensajería directa entre usuarios de una misma dirección.
 *
 * <p>
 * Quién puede escribirle a quién: el personal (administración, dirección y docentes) puede escribirle
 * a cualquier persona activa de la dirección; una familia o un estudiante solo al personal y a sus
 * familiares directos (padres de un estudiante, hijos de una madre o un padre).
 */
@Service
@Transactional
public class MensajeriaService {

    public static final List<String> REACCIONES_RAPIDAS = List.of("👍", "❤️", "😂", "😮", "😢", "🙏", "👏", "🎉",
            "✅", "👀");

    private static final Locale ES = Locale.forLanguageTag("es-CR");
    private static final int TAMANO_BANDEJA = 30;
    private static final int TAMANO_HISTORIAL = 50;
    private static final int MAX_NUEVOS = 300;
    private static final int MAX_PAGINAS_SINCRONIZADAS = 100;
    private static final int MAX_MENSAJES_SINCRONIZADOS = 1000;
    private static final int MAX_TEXTO = 4000;
    private static final int MAX_CONTACTOS = 30;
    private static final long MAX_ARCHIVO = 15L * 1024 * 1024;

    private static final List<String> COLORES_AVATAR = List.of(
            "azul", "verde", "violeta", "ambar", "turquesa", "rosa", "indigo", "naranja");

    private static final List<String> ROLES_PERSONAL = List.of("ROLE_ADMIN", "ROLE_DIRECTOR", "ROLE_DOCENTE");

    private static final Map<String, String> IMAGENES = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "gif", "image/gif", "webp",
            "image/webp");
    private static final Map<String, String> DOCUMENTOS = Map.of(
            "pdf", "application/pdf", "txt", "text/plain", "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xls", "application/vnd.ms-excel",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "ppt", "application/vnd.ms-powerpoint",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");

    private final ConversacionRepository conversacionRepository;
    private final MensajeRepository mensajeRepository;
    private final MensajeReaccionRepository reaccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final DireccionRepository direccionRepository;
    private final NotificacionService notificacionService;
    private final AlmacenamientoService almacenamientoService;
    private final ApplicationEventPublisher eventos;

    public MensajeriaService(ConversacionRepository conversacionRepository, MensajeRepository mensajeRepository,
            MensajeReaccionRepository reaccionRepository, UsuarioRepository usuarioRepository,
            DireccionRepository direccionRepository, NotificacionService notificacionService,
            AlmacenamientoService almacenamientoService, ApplicationEventPublisher eventos) {
        this.conversacionRepository = conversacionRepository;
        this.mensajeRepository = mensajeRepository;
        this.reaccionRepository = reaccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.direccionRepository = direccionRepository;
        this.notificacionService = notificacionService;
        this.almacenamientoService = almacenamientoService;
        this.eventos = eventos;
    }

    private static String colorAvatar(Usuario contacto) {
        return COLORES_AVATAR.get(Math.floorMod(contacto.getId(), COLORES_AVATAR.size()));
    }

    public static String enlace(Long conversacionId) {
        return "/comunicacion?c=" + conversacionId;
    }

    // ── Lista de conversaciones ───────────────────────────────────────────────

    /** {@code direccionId} es la dirección activa: solo sirve para marcar las conversaciones de otras direcciones. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MensajeriaVista.Resumen> listar(Long usuarioId, Long direccionId) {
        return resumir(conversacionRepository.listarDeUsuario(usuarioId), usuarioId, direccionId);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public MensajeriaVista.Bandeja bandeja(Long usuarioId, Long direccionId, String buscar, boolean sinLeer,
            int paginas, boolean mas) {
        String texto = Normalizer.normalize(buscar.strip().toLowerCase(ES), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        // Al cargar más se pide solo la página siguiente. Si un envío altera el orden,
        // se reconstruyen las páginas visibles para no perder conversaciones ni repetirlas.
        PageRequest pagina = mas ? PageRequest.of(paginas, TAMANO_BANDEJA)
                : PageRequest.of(0, TAMANO_BANDEJA * Math.min(MAX_PAGINAS_SINCRONIZADAS, paginas));
        var ids = conversacionRepository.idsBandeja(usuarioId, texto, sinLeer, pagina);
        var filas = ids.isEmpty() ? List.<Conversacion>of() : conversacionRepository.porIds(usuarioId, ids.getContent());
        int cargadas = mas ? paginas + 1 : pagina.getPageSize() / TAMANO_BANDEJA;
        return new MensajeriaVista.Bandeja(resumir(filas, usuarioId, direccionId), ids.hasNext(), cargadas);
    }

    private List<MensajeriaVista.Resumen> resumir(List<Conversacion> conversaciones, Long usuarioId, Long direccionId) {
        if (conversaciones.isEmpty()) {
            return List.of();
        }
        List<Long> ids = conversaciones.stream().map(Conversacion::getId).toList();
        Map<Long, Mensaje> ultimos = mensajeRepository.ultimosPorConversacion(ids).stream()
                .collect(Collectors.toMap(m -> m.getConversacion().getId(), m -> m));
        Map<Long, Long> noLeidos = new HashMap<>();
        for (Object[] fila : mensajeRepository.contarNoLeidosPorConversacion(ids, usuarioId)) {
            noLeidos.put((Long) fila[0], (Long) fila[1]);
        }

        LocalDateTime ahora = LocalDateTime.now();
        List<MensajeriaVista.Resumen> resumenes = new ArrayList<>(conversaciones.size());
        for (Conversacion c : conversaciones) {
            Mensaje ultimo = ultimos.get(c.getId());
            // Elegir un contacto abre el hilo, pero solo el primer envío lo incorpora a ambas listas.
            if (ultimo == null) {
                continue;
            }
            Usuario otro = c.getOtro(usuarioId);
            String rol = RolVista.principal(otro);
            resumenes.add(new MensajeriaVista.Resumen(c.getId(), otro.getNombre(), RolVista.iniciales(otro.getNombre()),
                    RolVista.etiqueta(rol), colorAvatar(otro), vistaPrevia(ultimo, usuarioId), horaLista(ultimo.getFecha(), ahora),
                    noLeidos.getOrDefault(c.getId(), 0L), otraDireccion(c, direccionId)));
        }
        return resumenes;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public long contarNoLeidos(Long usuarioId) {
        return mensajeRepository.contarNoLeidos(usuarioId);
    }

    // ── Hilo ──────────────────────────────────────────────────────────────────

    /** Abre la conversación: la marca como leída para quien la abre y apaga su notificación. */
    @Transactional(rollbackFor = Exception.class)
    public MensajeriaVista.Hilo abrir(Long conversacionId, Long usuarioId, Long direccionId) {
        return abrirDesde(conversacionId, usuarioId, direccionId, 0);
    }

    /** El cursor es el último id mostrado. Solo se confirma la lectura de mensajes que se van a entregar. */
    @Transactional(rollbackFor = Exception.class)
    public MensajeriaVista.Hilo abrirDesde(Long conversacionId, Long usuarioId, Long direccionActivaId, long desde) {
        return abrirDesde(conversacionId, usuarioId, direccionActivaId, desde, TAMANO_HISTORIAL);
    }

    @Transactional(rollbackFor = Exception.class)
    public MensajeriaVista.Hilo abrirDesde(Long conversacionId, Long usuarioId, Long direccionActivaId, long desde,
            int visibles) {
        Conversacion conversacion = requerir(conversacionId, usuarioId);
        int limite = Math.max(TAMANO_HISTORIAL, Math.min(visibles, MAX_MENSAJES_SINCRONIZADOS));
        List<Mensaje> mensajes = new ArrayList<>(
                mensajeRepository.recientes(conversacionId, desde, PageRequest.of(0, desde > 0 ? MAX_NUEVOS : limite + 1)));
        boolean hayAnteriores = desde > 0 ? mensajes.size() == MAX_NUEVOS : mensajes.size() > limite;
        if (desde == 0 && hayAnteriores) mensajes.remove(limite);
        if (!mensajes.isEmpty()) {
            Long hasta = mensajes.get(0).getId();
            if (hasta > conversacion.getUltimoLeido(usuarioId)
                    && conversacionRepository.avanzarLectura(conversacionId, usuarioId, hasta) > 0) {
                notificacionService.marcarLeidasPorEnlace(usuarioId, enlace(conversacionId));
                avisar(Tipo.LECTURA, conversacion, usuarioId, hasta);
            }
        }
        return prepararHilo(conversacion, usuarioId, direccionActivaId, mensajes, hayAnteriores);
    }

    /** Leer una página antigua no adelanta el recibo de lectura ni emite avisos. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public MensajeriaVista.Hilo anteriores(Long conversacionId, Long usuarioId, Long direccionId, long antes) {
        Conversacion conversacion = requerir(conversacionId, usuarioId);
        List<Mensaje> mensajes = new ArrayList<>(mensajeRepository.anteriores(conversacionId, antes,
                PageRequest.of(0, TAMANO_HISTORIAL + 1)));
        boolean hayAnteriores = mensajes.size() > TAMANO_HISTORIAL;
        if (hayAnteriores) mensajes.remove(TAMANO_HISTORIAL);
        return prepararHilo(conversacion, usuarioId, direccionId, mensajes, hayAnteriores);
    }

    private MensajeriaVista.Hilo prepararHilo(Conversacion conversacion, Long usuarioId, Long direccionActivaId,
            List<Mensaje> mensajes, boolean hayAnteriores) {
        Usuario otro = conversacion.getOtro(usuarioId);
        Long otroLeido = conversacion.getUltimoLeido(otro.getId());
        Collections.reverse(mensajes);

        Map<Long, List<MensajeReaccion>> reacciones = mensajes.isEmpty() ? Map.of()
                : reaccionRepository.findByMensajeIds(mensajes.stream().map(Mensaje::getId).toList()).stream()
                        .collect(Collectors.groupingBy(r -> r.getMensaje().getId()));

        LocalDateTime ahora = LocalDateTime.now();
        List<MensajeriaVista.Mensaje> vista = new ArrayList<>(mensajes.size());
        for (Mensaje m : mensajes) {
            vista.add(vistaMensaje(m, usuarioId, otroLeido, reacciones.getOrDefault(m.getId(), List.of()), ahora));
        }
        String rol = RolVista.principal(otro);
        return new MensajeriaVista.Hilo(conversacion.getId(), otro.getNombre(), RolVista.iniciales(otro.getNombre()),
                RolVista.etiqueta(rol), colorAvatar(otro), otraDireccion(conversacion, direccionActivaId), vista,
                otroLeido, hayAnteriores);
    }

    private MensajeriaVista.Mensaje vistaMensaje(Mensaje m, Long usuarioId, Long otroLeido,
            List<MensajeReaccion> reacciones, LocalDateTime ahora) {
        boolean mio = m.getAutor().getId().equals(usuarioId);
        String rol = RolVista.principal(m.getAutor());

        MensajeriaVista.Cita cita = null;
        Mensaje citado = m.getRespuestaA();
        if (citado != null) {
            String textoCitado = citado.getTexto() != null && !citado.getTexto().isBlank() ? citado.getTexto()
                    : citado.getArchivoNombre();
            cita = new MensajeriaVista.Cita(citado.getAutor().getId().equals(usuarioId) ? "Tú"
                    : citado.getAutor().getNombre(), recortar(textoCitado, 140));
        }
        MensajeriaVista.Archivo archivo = m.tieneArchivo()
                ? new MensajeriaVista.Archivo(m.getId(), m.getArchivoNombre(), FormatoVista.tamano(m.getArchivoTamano()),
                        Boolean.TRUE.equals(m.getArchivoImagen()))
                : null;

        return new MensajeriaVista.Mensaje(m.getId(), mio, mio ? "Tú" : m.getAutor().getNombre(),
                RolVista.iniciales(m.getAutor().getNombre()), mio ? "yo" : RolVista.clase(rol), etiquetaDia(m.getFecha(), ahora),
                m.getFecha().format(DateTimeFormatter.ofPattern("HH:mm")), m.getTexto(), cita, archivo, agruparReacciones(reacciones, usuarioId),
                mio && m.getId() <= otroLeido);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MensajeriaVista.Reaccion> reacciones(Long mensajeId, Long usuarioId) {
        Mensaje mensaje = mensajeRepository.findByIdConConversacion(mensajeId)
                .orElseThrow(() -> new IllegalArgumentException("Mensaje no encontrado"));
        validarAcceso(mensaje.getConversacion(), usuarioId);
        return agruparReacciones(reaccionRepository.findByMensajeIds(List.of(mensajeId)), usuarioId);
    }

    private List<MensajeriaVista.Reaccion> agruparReacciones(List<MensajeReaccion> reacciones, Long usuarioId) {
        Map<String, List<MensajeReaccion>> porEmoji = new LinkedHashMap<>();
        for (MensajeReaccion r : reacciones) {
            porEmoji.computeIfAbsent(r.getEmoji(), e -> new ArrayList<>()).add(r);
        }
        List<MensajeriaVista.Reaccion> chips = new ArrayList<>();
        porEmoji.forEach((emoji, lista) -> {
            boolean yo = lista.stream().anyMatch(r -> r.getUsuario().getId().equals(usuarioId));
            chips.add(new MensajeriaVista.Reaccion(emoji, lista.size(), yo, tituloReaccion(emoji, lista.size(), yo)));
        });

        return chips;
    }

    private void avisar(Tipo tipo, Conversacion conversacion, Long actor, Long mensaje) {
        eventos.publishEvent(new CambioMensajeria(tipo, conversacion.getId(), actor,
                conversacion.getOtro(actor).getId(), mensaje));
    }

    // ── Envío ─────────────────────────────────────────────────────────────────

    /**
     * Guarda el texto (si hay) y cada archivo como mensajes separados. Si se responde a otro mensaje,
     * solo el primero de ellos lleva la cita.
     */
    @Transactional(rollbackFor = Exception.class)
    public Long enviar(Long conversacionId, Long usuarioId, String texto, Long respuestaId,
            List<MultipartFile> archivos) throws IOException {
        Conversacion conversacion = conversacionRepository.paraEnviar(conversacionId, usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Conversación no encontrada"));
        Usuario autor = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        verificarVigente(conversacion, autor);

        String limpio = texto == null ? "" : texto.strip();
        if (limpio.length() > MAX_TEXTO) {
            throw new IllegalArgumentException("El mensaje es demasiado largo (máximo " + MAX_TEXTO + " caracteres).");
        }
        List<MultipartFile> adjuntos = archivos == null ? List.of()
                : archivos.stream().filter(a -> a != null && !a.isEmpty()).toList();
        if (limpio.isEmpty() && adjuntos.isEmpty()) {
            throw new IllegalArgumentException("Escribe un mensaje o adjunta un archivo.");
        }
        for (MultipartFile adjunto : adjuntos) {
            validarArchivo(adjunto);
        }

        Mensaje citado = null;
        if (respuestaId != null) {
            citado = mensajeRepository.findById(respuestaId)
                    .filter(m -> m.getConversacion().getId().equals(conversacionId))
                    .orElseThrow(() -> new IllegalArgumentException("El mensaje al que respondes ya no existe."));
        }

        Mensaje ultimo = null;
        if (!limpio.isEmpty()) {
            ultimo = guardarMensaje(conversacion, autor, limpio, citado);
            citado = null;
        }
        for (MultipartFile adjunto : adjuntos) {
            Mensaje m = nuevoMensaje(conversacion, autor, null, citado);
            citado = null;
            String ext = extension(adjunto.getOriginalFilename());
            m.setArchivoRuta(almacenamientoService.guardar(adjunto, conversacion.getDireccion(), "mensajeria",
                    String.valueOf(conversacion.getId())));
            m.setArchivoNombre(nombreVisible(adjunto.getOriginalFilename()));
            m.setArchivoTamano(adjunto.getSize());
            m.setArchivoImagen(IMAGENES.containsKey(ext));
            m.setArchivoTipoContenido(IMAGENES.containsKey(ext) ? IMAGENES.get(ext) : DOCUMENTOS.get(ext));
            ultimo = mensajeRepository.save(m);
        }

        conversacion.setFechaUltimoMensaje(ultimo.getFecha());
        conversacion.marcarLeidoHasta(usuarioId, ultimo.getId());
        conversacionRepository.save(conversacion);
        notificar(conversacion, autor, ultimo);
        avisar(Tipo.MENSAJE, conversacion, usuarioId, ultimo.getId());
        return ultimo.getId();
    }

    private Mensaje guardarMensaje(Conversacion conversacion, Usuario autor, String texto, Mensaje citado) {
        return mensajeRepository.save(nuevoMensaje(conversacion, autor, texto, citado));
    }

    private Mensaje nuevoMensaje(Conversacion conversacion, Usuario autor, String texto, Mensaje citado) {
        Mensaje m = new Mensaje();
        m.setConversacion(conversacion);
        m.setAutor(autor);
        m.setTexto(texto);
        m.setRespuestaA(citado);
        return m;
    }

    private void validarArchivo(MultipartFile archivo) {
        String ext = extension(archivo.getOriginalFilename());
        if (!IMAGENES.containsKey(ext) && !DOCUMENTOS.containsKey(ext)) {
            throw new IllegalArgumentException(
                    "Formato no permitido. Usa PDF, Word, Excel, PowerPoint, texto o imágenes (JPG, PNG, GIF, WEBP).");
        }
        if (archivo.getSize() > MAX_ARCHIVO) {
            throw new IllegalArgumentException("Cada archivo puede pesar como máximo 15 MB.");
        }
    }

    /** Una notificación sin leer por conversación, con el conteo de lo que el destinatario no ha visto. */
    private void notificar(Conversacion conversacion, Usuario autor, Mensaje ultimo) {
        Usuario destino = conversacion.getOtro(autor.getId());
        long pendientes = mensajeRepository.contarPendientes(conversacion.getId(), destino.getId(),
                conversacion.getUltimoLeido(destino.getId()));
        String texto = pendientes <= 1
                ? autor.getNombre() + ": " + vistaPrevia(ultimo, destino.getId())
                : autor.getNombre() + " te envió " + pendientes + " mensajes nuevos";
        notificacionService.reemplazarPorEnlace(destino, recortar(texto, 290), enlace(conversacion.getId()));
    }

    // ── Reacciones ────────────────────────────────────────────────────────────

    /** Pone o quita la reacción del usuario y devuelve el id de la conversación afectada. */
    @Transactional(rollbackFor = Exception.class)
    public Long reaccionar(Long mensajeId, String emoji, Long usuarioId) {
        String limpio = emoji == null ? "" : emoji.strip();
        if (limpio.isEmpty() || limpio.length() > 16 || limpio.codePoints().anyMatch(Character::isLetter)) {
            throw new IllegalArgumentException("Reacción no válida.");
        }
        Mensaje mensaje = mensajeRepository.findByIdConConversacion(mensajeId)
                .orElseThrow(() -> new IllegalArgumentException("Mensaje no encontrado"));
        Conversacion conversacion = mensaje.getConversacion();
        validarAcceso(conversacion, usuarioId);

        var existente = reaccionRepository.buscar(mensajeId, usuarioId, limpio);
        if (existente.isPresent()) {
            reaccionRepository.delete(existente.get());
        } else {
            MensajeReaccion reaccion = new MensajeReaccion();
            reaccion.setMensaje(mensaje);
            reaccion.setUsuario(usuarioRepository.getReferenceById(usuarioId));
            reaccion.setEmoji(limpio);
            reaccionRepository.save(reaccion);
        }
        avisar(Tipo.REACCION, conversacion, usuarioId, mensajeId);
        return conversacion.getId();
    }

    // ── Contactos y nuevas conversaciones ─────────────────────────────────────

    /** Resuelve los accesos del listado completo sin cargar las direcciones de cada persona. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Set<Long> destinatariosPermitidos(Usuario yo, Long direccionId, List<Usuario> personas) {
        List<Long> candidatos = personas.stream()
                .filter(otro -> !yo.getId().equals(otro.getId()) && vinculoPermitido(yo, otro))
                .map(Usuario::getId).toList();
        return candidatos.isEmpty() ? Set.of()
                : Set.copyOf(usuarioRepository.idsActivosEnDireccion(direccionId, candidatos));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<MensajeriaVista.Contacto> contactos(Long usuarioId, Long direccionId, String busqueda) {
        Usuario yo = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        Map<Long, Usuario> candidatos = new LinkedHashMap<>();
        if (esPersonal(yo)) {
            usuarioRepository.findActivosByDireccionId(direccionId).forEach(u -> candidatos.put(u.getId(), u));
        } else {
            usuarioRepository.findActivosByDireccionIdAndRolIn(direccionId, ROLES_PERSONAL)
                    .forEach(u -> candidatos.put(u.getId(), u));
            familiares(yo).stream().filter(u -> Boolean.TRUE.equals(u.getActivo()) && enDireccion(u, direccionId))
                    .forEach(u -> candidatos.put(u.getId(), u));
        }
        candidatos.remove(usuarioId);

        // Los familiares directos van primero para que el tope de resultados no los deje fuera.
        Set<Long> familiaresIds = familiares(yo).stream().map(Usuario::getId).collect(Collectors.toSet());
        String filtro = FormatoVista.normalizar(busqueda);
        return candidatos.values().stream()
                .filter(u -> filtro.isEmpty() || FormatoVista.normalizar(u.getNombre()).contains(filtro)
                        || FormatoVista.normalizar(u.getEmail()).contains(filtro))
                .sorted(Comparator.<Usuario, Boolean>comparing(u -> !familiaresIds.contains(u.getId()))
                        .thenComparing(u -> FormatoVista.normalizar(u.getNombre())))
                .limit(MAX_CONTACTOS)
                .map(u -> {
                    String rol = RolVista.principal(u);
                    return new MensajeriaVista.Contacto(u.getId(), u.getNombre(), RolVista.iniciales(u.getNombre()),
                            RolVista.etiqueta(rol), colorAvatar(u));
                })
                .toList();
    }

    /** Devuelve la conversación existente con esa persona o crea una nueva si el permiso lo admite. */
    @Transactional(rollbackFor = Exception.class)
    public Long abrirOCrear(Long usuarioId, Long otroId, Long direccionId) {
        Usuario yo = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        Usuario otro = usuarioRepository.findById(otroId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        if (!puedeEscribir(yo, otro, direccionId)) {
            throw new IllegalArgumentException("No puedes iniciar una conversación con esa persona.");
        }
        Long a = Math.min(usuarioId, otroId);
        Long b = Math.max(usuarioId, otroId);
        return conversacionRepository.buscarPar(direccionId, a, b).map(Conversacion::getId).orElseGet(() -> {
            Direccion direccion = direccionRepository.findById(direccionId)
                    .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
            Conversacion nueva = new Conversacion();
            nueva.setDireccion(direccion);
            nueva.setUsuarioA(a.equals(usuarioId) ? yo : otro);
            nueva.setUsuarioB(a.equals(usuarioId) ? otro : yo);
            return conversacionRepository.save(nueva).getId();
        });
    }

    // ── Archivos adjuntos ─────────────────────────────────────────────────────

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public MensajeriaVista.ArchivoDescarga archivo(Long mensajeId, Long usuarioId) {
        Mensaje mensaje = mensajeRepository.findByIdConConversacion(mensajeId)
                .orElseThrow(() -> new IllegalArgumentException("Archivo no encontrado"));
        validarAcceso(mensaje.getConversacion(), usuarioId);
        if (!mensaje.tieneArchivo()) {
            throw new IllegalArgumentException("El mensaje no tiene archivo");
        }
        return new MensajeriaVista.ArchivoDescarga(almacenamientoService.resolver(mensaje.getArchivoRuta()),
                mensaje.getArchivoNombre(), mensaje.getArchivoTipoContenido(),
                Boolean.TRUE.equals(mensaje.getArchivoImagen()));
    }

    // ── Reglas de acceso ──────────────────────────────────────────────────────

    private Conversacion requerir(Long conversacionId, Long usuarioId) {
        Conversacion conversacion = conversacionRepository.findByIdConUsuarios(conversacionId)
                .orElseThrow(() -> new IllegalArgumentException("Conversación no encontrada"));
        validarAcceso(conversacion, usuarioId);
        return conversacion;
    }

    private void validarAcceso(Conversacion conversacion, Long usuarioId) {
        if (!conversacion.participa(usuarioId)) {
            throw new IllegalArgumentException("Conversación no encontrada");
        }
    }

    /** Antes de escribir se revisa que el permiso siga vigente (por ejemplo, que nadie haya sido desactivado). */
    private void verificarVigente(Conversacion conversacion, Usuario yo) {
        Usuario otro = conversacion.getOtro(yo.getId());
        if (!puedeEscribir(yo, otro, conversacion.getDireccion().getId())) {
            throw new IllegalArgumentException("Ya no puedes enviar mensajes a esta persona.");
        }
    }

    private boolean puedeEscribir(Usuario yo, Usuario otro, Long direccionId) {
        if (yo.getId().equals(otro.getId()) || !Boolean.TRUE.equals(otro.getActivo())
                || !enDireccion(otro, direccionId)) {
            return false;
        }
        return vinculoPermitido(yo, otro);
    }

    private boolean vinculoPermitido(Usuario yo, Usuario otro) {
        return esPersonal(yo) || esPersonal(otro)
                || familiares(yo).stream().anyMatch(f -> f.getId().equals(otro.getId()));
    }

    private boolean esPersonal(Usuario usuario) {
        return usuario.getRoles().stream().anyMatch(r -> ROLES_PERSONAL.contains(r.getNombre()));
    }

    private Set<Usuario> familiares(Usuario usuario) {
        Set<Usuario> familiares = new HashSet<>();
        Set<String> roles = usuario.getRoles().stream().map(Rol::getNombre).collect(Collectors.toSet());
        if (roles.contains("ROLE_PADRE")) {
            familiares.addAll(usuario.getEstudiantes());
        }
        if (roles.contains("ROLE_ESTUDIANTE")) {
            familiares.addAll(usuario.getPadres());
        }
        return familiares;
    }

    private boolean enDireccion(Usuario usuario, Long direccionId) {
        return usuario.getDirecciones().stream().anyMatch(d -> d.getId().equals(direccionId));
    }

    // ── Formato ───────────────────────────────────────────────────────────────

    /** Nombre de la dirección de la conversación cuando no es la activa; null si es la misma. */
    private static String otraDireccion(Conversacion conversacion, Long direccionActivaId) {
        Direccion direccion = conversacion.getDireccion();
        return direccion.getId().equals(direccionActivaId) ? null : direccion.getPresentacion();
    }

    private String vistaPrevia(Mensaje mensaje, Long usuarioId) {
        String cuerpo;
        if (mensaje.getTexto() != null && !mensaje.getTexto().isBlank()) {
            cuerpo = recortar(mensaje.getTexto().replaceAll("\\s+", " "), 80);
        } else if (Boolean.TRUE.equals(mensaje.getArchivoImagen())) {
            cuerpo = "📷 Foto";
        } else {
            cuerpo = "📎 " + mensaje.getArchivoNombre();
        }
        return mensaje.getAutor().getId().equals(usuarioId) ? "Tú: " + cuerpo : cuerpo;
    }

    private static String recortar(String texto, int max) {
        if (texto == null) {
            return "";
        }
        return texto.length() <= max ? texto : texto.substring(0, max - 1).stripTrailing() + "…";
    }

    private static String horaLista(LocalDateTime fecha, LocalDateTime ahora) {
        LocalDate dia = fecha.toLocalDate();
        LocalDate hoy = ahora.toLocalDate();
        if (dia.equals(hoy)) {
            return fecha.format(DateTimeFormatter.ofPattern("HH:mm"));
        }
        if (dia.equals(hoy.minusDays(1))) {
            return "Ayer";
        }
        if (dia.isAfter(hoy.minusDays(7))) {
            return FormatoVista.capitalizar(fecha.format(DateTimeFormatter.ofPattern("EEE", ES)).replace(".", ""));
        }
        return fecha.format(DateTimeFormatter.ofPattern("dd/MM/yy"));
    }

    private static String etiquetaDia(LocalDateTime fecha, LocalDateTime ahora) {
        LocalDate dia = fecha.toLocalDate();
        LocalDate hoy = ahora.toLocalDate();
        if (dia.equals(hoy)) {
            return "Hoy";
        }
        if (dia.equals(hoy.minusDays(1))) {
            return "Ayer";
        }
        return FormatoVista.capitalizar(fecha.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)));
    }

    private static String tituloReaccion(String emoji, long cantidad, boolean yo) {
        if (yo) {
            return cantidad == 1 ? "Reaccionaste con " + emoji
                    : "Tú y " + (cantidad - 1) + (cantidad == 2 ? " persona más" : " más") + " reaccionaron con "
                            + emoji;
        }
        return cantidad + (cantidad == 1 ? " persona reaccionó con " : " personas reaccionaron con ") + emoji;
    }

    private static String extension(String nombre) {
        if (nombre == null || !nombre.contains(".")) {
            return "";
        }
        return nombre.substring(nombre.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    /** Nombre para mostrar: solo el último tramo (algunos navegadores envían la ruta completa). */
    private static String nombreVisible(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return "archivo";
        }
        String limpio = nombre.replace('\\', '/');
        return recortar(limpio.substring(limpio.lastIndexOf('/') + 1), 200);
    }

}
