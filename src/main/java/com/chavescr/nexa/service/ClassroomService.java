package com.chavescr.nexa.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.ContextoClase;
import com.chavescr.nexa.dto.FilaEntrega;
import com.chavescr.nexa.dto.FilaNota;
import com.chavescr.nexa.dto.RolClase;
import com.chavescr.nexa.dto.TarjetaClase;
import com.chavescr.nexa.entity.ClassroomAdjunto;
import com.chavescr.nexa.entity.ClassroomClase;
import com.chavescr.nexa.entity.ClassroomComentario;
import com.chavescr.nexa.entity.ClassroomEntrega;
import com.chavescr.nexa.entity.ClassroomPublicacion;
import com.chavescr.nexa.entity.ClaveComponente;
import com.chavescr.nexa.entity.Componente;
import com.chavescr.nexa.entity.EstadoEntrega;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.TelefonoUsuario;
import com.chavescr.nexa.entity.TipoPublicacion;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.ClassroomAdjuntoRepository;
import com.chavescr.nexa.repository.ClassroomClaseRepository;
import com.chavescr.nexa.repository.ClassroomComentarioRepository;
import com.chavescr.nexa.repository.ClassroomEntregaRepository;
import com.chavescr.nexa.repository.ClassroomPublicacionRepository;
import com.chavescr.nexa.repository.ClassroomPublicacionRepository.ResumenAnuncio;
import com.chavescr.nexa.repository.ComponenteRepository;
import com.chavescr.nexa.repository.HorarioLeccionRepository;
import com.chavescr.nexa.repository.UsuarioRepository;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Classroom: las clases salen del horario (docente + materia + sección) y sus miembros se derivan
 * de él y de la sección de cada estudiante, así que no hay inscripciones que mantener.
 * Las tareas calificables se apoyan en {@link ComponenteService}: crean su componente de
 * evaluación y registran las notas ahí, para que lleguen a Gestión Académica y a los promedios.
 */
@Service
@Transactional
public class ClassroomService {

    private static final Logger log = LoggerFactory.getLogger(ClassroomService.class);
    private static final Set<String> ROLES_SUPERVISION = Set.of("ROLE_ADMIN", "ROLE_DIRECTOR");
    private static final int MAX_ADJUNTOS = 10;
    private static final ObjectMapper JSON_MARCAS = new ObjectMapper()
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final PageRequest LOTE_TABLON = PageRequest.of(0, 10);

    private final ClassroomClaseRepository claseRepository;
    private final ClassroomPublicacionRepository publicacionRepository;
    private final ClassroomEntregaRepository entregaRepository;
    private final ClassroomComentarioRepository comentarioRepository;
    private final ClassroomAdjuntoRepository adjuntoRepository;
    private final HorarioLeccionRepository horarioRepository;
    private final UsuarioRepository usuarioRepository;
    private final ComponenteRepository componenteRepository;
    private final ComponenteService componenteService;
    private final GestionAcademicaService gestionAcademicaService;
    private final AlmacenamientoService almacenamientoService;
    private final AlmacenObjetos almacen;
    private final ClassroomPdfService pdfService;
    private final SubgrupoService subgrupoService;

    public ClassroomService(ClassroomClaseRepository claseRepository,
            ClassroomPublicacionRepository publicacionRepository,
            ClassroomEntregaRepository entregaRepository,
            ClassroomComentarioRepository comentarioRepository,
            ClassroomAdjuntoRepository adjuntoRepository,
            HorarioLeccionRepository horarioRepository,
            UsuarioRepository usuarioRepository,
            ComponenteRepository componenteRepository,
            ComponenteService componenteService,
            GestionAcademicaService gestionAcademicaService,
            AlmacenamientoService almacenamientoService,
            AlmacenObjetos almacen,
            ClassroomPdfService pdfService,
            SubgrupoService subgrupoService) {
        this.claseRepository = claseRepository;
        this.publicacionRepository = publicacionRepository;
        this.entregaRepository = entregaRepository;
        this.comentarioRepository = comentarioRepository;
        this.adjuntoRepository = adjuntoRepository;
        this.horarioRepository = horarioRepository;
        this.usuarioRepository = usuarioRepository;
        this.componenteRepository = componenteRepository;
        this.componenteService = componenteService;
        this.gestionAcademicaService = gestionAcademicaService;
        this.almacenamientoService = almacenamientoService;
        this.almacen = almacen;
        this.pdfService = pdfService;
        this.subgrupoService = subgrupoService;
    }

    // ── Clases ────────────────────────────────────────────────────────────────

    // Escritura: materializa la primera vez las clases del horario que aún no existen.
    @Transactional(rollbackFor = Exception.class)
    public List<TarjetaClase> listarClases(Long direccionId, Long usuarioId, Set<String> roles) {
        Usuario usuario = usuario(usuarioId);
        Map<String, Integer> totales = new HashMap<>();
        List<TarjetaClase> tarjetas = new ArrayList<>();

        PeriodoAcademico periodo = componenteService.obtenerPeriodoActivoOpcional(direccionId);
        Long periodoId = periodo == null ? null : periodo.getId();
        for (Grupo grupo : gruposHorario(direccionId)) {
            RolClase rol = rolEn(direccionId, periodoId, grupo.nivel().getId(), grupo.materia().getId(),
                    grupo.docentes(), usuario, roles);
            if (rol == null) {
                continue;
            }
            ClassroomClase clase = asegurarClase(direccionId, grupo);
            int totalEstudiantes = totales.computeIfAbsent(
                    grupo.nivel().getId() + "-" + grupo.materia().getId(),
                    clave -> subgrupoService.deMateria(direccionId, periodoId, grupo.nivel().getId(),
                            grupo.materia().getId(),
                            usuarioRepository.findEstudiantesActivosByNivelId(grupo.nivel().getId())).size());
            List<ClassroomPublicacion> proximas = rol.isEstudiante() ? proximasSinEntregar(clase, usuarioId) : List.of();
            long porRevisar = rol.isDocente()
                    ? entregaRepository.countByPublicacionClaseIdAndEstado(clase.getId(), EstadoEntrega.ENTREGADA)
                    : 0;
            tarjetas.add(new TarjetaClase(clase, rol, nombres(grupo.docentes()), totalEstudiantes, proximas,
                    porRevisar));
        }
        return tarjetas;
    }

    /**
     * Las mismas clases que vería el usuario, sin crear las que todavía no existen.
     * El chat no puede llamar a {@link #listarClases} porque esa consulta inserta filas.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<ClaseVisible> listarClasesLectura(Long direccionId, Long usuarioId, Set<String> roles) {
        Usuario usuario = usuario(usuarioId);
        PeriodoAcademico periodo = componenteService.obtenerPeriodoActivoOpcional(direccionId);
        Long periodoId = periodo == null ? null : periodo.getId();
        List<ClaseVisible> visibles = new ArrayList<>();
        for (Grupo grupo : gruposHorario(direccionId)) {
            RolClase rol = rolEn(direccionId, periodoId, grupo.nivel().getId(), grupo.materia().getId(),
                    grupo.docentes(), usuario, roles);
            if (rol == null) {
                continue;
            }
            ClassroomClase clase = claseRepository.findByDireccionIdAndMateriaIdAndNivelId(direccionId,
                    grupo.materia().getId(), grupo.nivel().getId()).orElse(null);
            int estudiantes = subgrupoService.deMateria(direccionId, periodoId, grupo.nivel().getId(),
                    grupo.materia().getId(),
                    usuarioRepository.findEstudiantesActivosByNivelId(grupo.nivel().getId())).size();
            long porRevisar = clase != null && rol.isDocente()
                    ? entregaRepository.countByPublicacionClaseIdAndEstado(clase.getId(), EstadoEntrega.ENTREGADA)
                    : 0;
            visibles.add(new ClaseVisible(clase == null ? null : clase.getId(), grupo.materia().getNombre(),
                    grupo.nivel().getGrado() + "-" + grupo.nivel().getSeccion(), nombres(grupo.docentes()),
                    rol.name(), estudiantes, porRevisar));
        }
        return visibles;
    }

    /** Clase que el usuario ya puede ver, sin materializarla. */
    public record ClaseVisible(Long id, String materia, String seccion, String docentes, String rol, int estudiantes,
            long porRevisar) {
    }

    /** Abre una clase validando que el usuario pertenezca a ella; si no, AccessDeniedException. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ContextoClase contexto(Long direccionId, Long claseId, Long usuarioId, Set<String> roles) {
        ClassroomClase clase = claseRepository.findByIdAndDireccionId(claseId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Clase no encontrada"));
        Usuario usuario = usuario(usuarioId);
        List<Usuario> docentes = gruposHorario(direccionId).stream()
                .filter(g -> g.materia().getId().equals(clase.getMateria().getId())
                        && g.nivel().getId().equals(clase.getNivel().getId()))
                .findFirst()
                .map(Grupo::docentes)
                .orElse(List.of());
        RolClase rol = rolEn(direccionId, periodoId(direccionId), clase.getNivel().getId(), clase.getMateria().getId(),
                docentes, usuario, roles);
        if (rol == null) {
            throw new AccessDeniedException("No perteneces a esta clase");
        }
        return new ContextoClase(clase, rol, usuario, docentes);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> estudiantes(ContextoClase ctx) {
        Long periodoId = periodoId(ctx.getClase().getDireccion().getId());
        return subgrupoService.deMateria(ctx.getClase().getDireccion().getId(), periodoId,
                ctx.getClase().getNivel().getId(), ctx.getClase().getMateria().getId(),
                usuarioRepository.findEstudiantesActivosByNivelId(ctx.getClase().getNivel().getId()));
    }

    public record ContactoPersona(String nombre, String correo, List<String> telefonos) {
        static ContactoPersona de(Usuario persona) {
            List<String> numeros = persona.getTelefonosVisibles().stream()
                    .map(TelefonoUsuario::getNumero)
                    .filter(numero -> numero != null && !numero.isBlank())
                    .distinct().toList();
            return new ContactoPersona(persona.getNombre(), persona.getEmail(), numeros);
        }
    }

    public record FichaEstudiante(ContactoPersona estudiante, Integer edad, List<ContactoPersona> encargados) {
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public FichaEstudiante fichaEstudiante(ContextoClase ctx, Long estudianteId) {
        exigirDocente(ctx);
        Long direccionId = ctx.getDireccionId();
        Long nivelId = ctx.getClase().getNivel().getId();
        Usuario estudiante = usuarioRepository.findEstudianteActivoConNivel(estudianteId, direccionId)
                .filter(e -> e.getNivelAcademico() != null && nivelId.equals(e.getNivelAcademico().getId()))
                .filter(e -> subgrupoService.asiste(e.getId(), direccionId, periodoId(direccionId),
                        nivelId, ctx.getClase().getMateria().getId()))
                .orElseThrow(() -> new IllegalArgumentException("El estudiante no pertenece a esta clase"));
        List<ContactoPersona> encargados = usuarioRepository.findEncargadosActivosEnDireccion(estudianteId, direccionId)
                .stream().map(ContactoPersona::de).toList();
        LocalDate nacimiento = estudiante.getFechaNacimiento();
        LocalDate hoy = LocalDate.now();
        Integer edad = nacimiento == null || nacimiento.isAfter(hoy) ? null : Period.between(nacimiento, hoy).getYears();
        return new FichaEstudiante(ContactoPersona.de(estudiante), edad, encargados);
    }

    // ── Publicaciones (tablón, tareas, materiales) ────────────────────────────

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<ClassroomPublicacion> tablon(ContextoClase ctx) {
        return publicacionRepository.findByClaseIdOrderByFechaCreacionDesc(ctx.getClase().getId());
    }

    public enum OrdenTablon {
        RECIENTES, ANTIGUAS, REACCIONES
    }

    public record CursorTablon(long id, LocalDateTime fecha, int reacciones) {
    }

    public record LoteTablon(List<ClassroomPublicacion> publicaciones, Map<Long, ResumenAnuncio> resumenes,
            OrdenTablon orden, CursorTablon siguiente) {
    }

    // El cursor conserva los criterios de la última tarjeta, incluso si luego se elimina.
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public LoteTablon loteTablon(ContextoClase ctx, OrdenTablon orden, CursorTablon cursor) {
        Long claseId = ctx.getClase().getId();
        long id = cursor == null ? 0 : cursor.id();
        LocalDateTime fecha = cursor == null ? null : cursor.fecha();
        var lote = switch (orden) {
            case RECIENTES -> publicacionRepository.masRecientes(claseId, fecha, id, LOTE_TABLON);
            case ANTIGUAS -> publicacionRepository.masAntiguas(claseId, fecha, id, LOTE_TABLON);
            case REACCIONES -> publicacionRepository.masReacciones(claseId, fecha, id,
                    cursor == null ? 0 : cursor.reacciones(), LOTE_TABLON);
        };
        List<ClassroomPublicacion> publicaciones = lote.getContent();
        List<Long> anuncios = publicaciones.stream().filter(p -> p.getTipo() == TipoPublicacion.ANUNCIO)
                .map(ClassroomPublicacion::getId).toList();
        Map<Long, ResumenAnuncio> resumenes = anuncios.isEmpty() ? Map.of()
                : publicacionRepository.resumenAnuncios(claseId, anuncios, ctx.getUsuario()).stream()
                        .collect(Collectors.toMap(ResumenAnuncio::getId, Function.identity()));
        CursorTablon siguiente = null;
        if (lote.hasNext()) {
            ClassroomPublicacion ultima = publicaciones.get(publicaciones.size() - 1);
            ResumenAnuncio resumen = resumenes.get(ultima.getId());
            siguiente = new CursorTablon(ultima.getId(), ultima.getFechaCreacion(),
                    resumen == null ? 0 : resumen.getCantidad());
        }
        return new LoteTablon(publicaciones, resumenes, orden, siguiente);
    }

    /** Tareas o materiales agrupados por tema: primero los sin tema (clave ""), luego por nombre. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<String, List<ClassroomPublicacion>> porTema(ContextoClase ctx, TipoPublicacion tipo) {
        List<ClassroomPublicacion> lista = publicacionRepository
                .findByClaseIdAndTipoOrderByFechaCreacionDesc(ctx.getClase().getId(), tipo);
        Map<String, List<ClassroomPublicacion>> grupos = new LinkedHashMap<>();
        List<ClassroomPublicacion> sinTema = lista.stream().filter(p -> p.getTema() == null).toList();
        if (!sinTema.isEmpty()) {
            grupos.put("", sinTema);
        }
        lista.stream()
                .filter(p -> p.getTema() != null)
                .collect(Collectors.groupingBy(ClassroomPublicacion::getTema, () -> new java.util.TreeMap<>(
                        String.CASE_INSENSITIVE_ORDER), Collectors.toList()))
                .forEach(grupos::put);
        return grupos;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Set<String> temas(ContextoClase ctx) {
        Set<String> temas = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (ClassroomPublicacion p : publicacionRepository.findByClaseIdOrderByFechaCreacionDesc(ctx.getClase().getId())) {
            if (p.getTema() != null) {
                temas.add(p.getTema());
            }
        }
        return temas;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ClassroomPublicacion publicacion(ContextoClase ctx, Long publicacionId) {
        return publicacionRepository.findByIdAndClaseId(publicacionId, ctx.getClase().getId())
                .orElseThrow(() -> new IllegalArgumentException("Publicación no encontrada"));
    }

    /** Solo enlaza filas visibles en la materia, sección y período de Gestión Académica. */
    @Transactional(rollbackFor = Exception.class)
    public Set<Long> componentesGestionables(ContextoClase ctx, Map<String, List<ClassroomPublicacion>> grupos) {
        if (!ctx.getRol().isDocente() || grupos.isEmpty()) {
            return Set.of();
        }
        Long direccionId = ctx.getDireccionId();
        Long periodoId = periodoId(direccionId);
        if (periodoId == null) {
            return Set.of();
        }
        Long nivelId = ctx.getClase().getNivel().getId();
        Long materiaId = ctx.getClase().getMateria().getId();
        Set<ClaveComponente> claves = grupos.values().stream().flatMap(List::stream)
                .filter(ClassroomPublicacion::isCalificable)
                .map(ClassroomPublicacion::getClaveComponente).collect(Collectors.toSet());
        Set<Long> ids = new HashSet<>();
        for (var pestana : gestionAcademicaService.pestanas(direccionId, materiaId)) {
            if (claves.contains(pestana.getClave())) {
                componenteService.listar(direccionId, pestana.getClave(), nivelId, materiaId, periodoId)
                        .forEach(componente -> ids.add(componente.getId()));
            }
        }
        return ids;
    }

    public record PonderacionTarea(int pesoRubro, double pesoFinal, Integer puntosTotales) {}

    /** El reparto del rubro incluye todas sus actividades, incluso las que aún no tienen nota. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PonderacionTarea ponderacionTarea(ContextoClase ctx, ClassroomPublicacion tarea) {
        if (!tarea.isCalificable()) {
            return null;
        }
        Long direccionId = ctx.getDireccionId();
        Long nivelId = ctx.getClase().getNivel().getId();
        Long materiaId = ctx.getClase().getMateria().getId();
        Componente componente = componenteRepository.findByIdAndDireccionId(tarea.getComponenteId(), direccionId)
                .filter(c -> nivelId.equals(c.getNivel().getId()) && c.getMateria() != null
                        && materiaId.equals(c.getMateria().getId()))
                .orElse(null);
        if (componente == null) {
            return null;
        }
        Long periodoId = componente.getPeriodo() == null ? null : componente.getPeriodo().getId();
        ClaveComponente clave = componente.getClave();
        List<Componente> actividades = componenteService.listar(direccionId, clave, nivelId, materiaId, periodoId);
        Double pesoInterno = componenteService.calcularPesosEfectivos(actividades).get(componente.getId());
        if (pesoInterno == null) {
            return null;
        }
        int rubro = gestionAcademicaService.pesoRubro(direccionId, materiaId, clave);
        return new PonderacionTarea(rubro, rubro * pesoInterno / 100.0, componente.getPuntosTotales());
    }

    /** Porcentaje fijo del componente vinculado a la tarea (null = ponderado automático). */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Integer porcentajeComponente(ContextoClase ctx, ClassroomPublicacion tarea) {
        if (tarea.getComponenteId() == null) {
            return null;
        }
        return componenteRepository.findByIdAndDireccionId(tarea.getComponenteId(), ctx.getDireccionId())
                .map(Componente::getPorcentaje)
                .orElse(null);
    }

    @Transactional(rollbackFor = Exception.class)
    public ClassroomPublicacion guardarPublicacion(ContextoClase ctx, Long publicacionId, TipoPublicacion tipo,
            DatosPublicacion datos) throws IOException {
        exigirDocente(ctx);
        ClassroomPublicacion pub;
        if (publicacionId != null) {
            pub = publicacion(ctx, publicacionId);
            pub.setFechaEdicion(LocalDateTime.now());
        } else {
            if (tipo == null) {
                throw new IllegalArgumentException("Tipo de publicación no válido");
            }
            pub = new ClassroomPublicacion();
            pub.setClase(ctx.getClase());
            pub.setTipo(tipo);
            pub.setAutor(ctx.getUsuario());
        }

        String titulo = texto(datos.titulo(), 200, "El título");
        String contenido = texto(datos.contenido(), 5000, "El contenido");
        List<MultipartFile> archivos = archivosValidos(datos.archivos());
        List<String> enlaces = enlaces(datos.enlaces());
        List<Long> quitar = datos.quitarAdjuntos() != null ? datos.quitarAdjuntos() : List.of();
        long adjuntosFinales = pub.getAdjuntos().stream().filter(a -> !quitar.contains(a.getId())).count()
                + archivos.size() + enlaces.size();
        if (adjuntosFinales > MAX_ADJUNTOS) {
            throw new IllegalArgumentException("Máximo " + MAX_ADJUNTOS + " adjuntos por publicación");
        }

        if (pub.getTipo() == TipoPublicacion.ANUNCIO) {
            if (contenido == null && adjuntosFinales == 0) {
                throw new IllegalArgumentException("Escribe algo o adjunta un archivo para publicar el anuncio");
            }
            pub.setTitulo(null);
        } else {
            if (titulo == null) {
                throw new IllegalArgumentException("El título es obligatorio");
            }
            pub.setTitulo(titulo);
            pub.setTema(texto(datos.tema(), 100, "El tema"));
        }
        pub.setContenido(contenido);

        if (pub.getTipo() == TipoPublicacion.TAREA) {
            if (datos.puntosTotales() != null && datos.puntosTotales() < 1) {
                throw new IllegalArgumentException("Los puntos deben ser mayores a cero");
            }
            pub.setFechaEntrega(datos.fechaEntrega());
            pub.setPuntosTotales(datos.puntosTotales());
            pub.setRubrica(texto(datos.rubrica(), 5000, "La rúbrica"));
        }
        publicacionRepository.save(pub);

        if (pub.getTipo() == TipoPublicacion.TAREA) {
            sincronizarComponente(ctx, pub, datos.claveComponente(), datos.porcentaje());
        }

        List<ClassroomAdjunto> quitados = pub.getAdjuntos().stream().filter(a -> quitar.contains(a.getId())).toList();
        pub.getAdjuntos().removeAll(quitados);
        eliminarArchivosAlConfirmar(pub, quitados);
        agregarAdjuntos(pub, pub.getAdjuntos(), a -> a.setPublicacion(pub), archivos, enlaces);
        return publicacionRepository.save(pub);
    }

    @Transactional(rollbackFor = Exception.class)
    public TipoPublicacion eliminarPublicacion(ContextoClase ctx, Long publicacionId) {
        exigirDocente(ctx);
        ClassroomPublicacion pub = publicacion(ctx, publicacionId);
        if (componenteVigente(ctx, pub)) {
            // Lanza si el componente ya tiene notas: no se borran calificaciones en silencio
            componenteService.eliminar(ctx.getDireccionId(), pub.getComponenteId());
        }
        List<ClassroomAdjunto> adjuntos = new ArrayList<>(pub.getAdjuntos());
        pub.getEntregas().forEach(e -> adjuntos.addAll(e.getAdjuntos()));
        publicacionRepository.delete(pub);
        eliminarArchivosAlConfirmar(pub, adjuntos);
        return pub.getTipo();
    }

    // ── Interacciones de los anuncios ────────────────────────────────────────

    private ClassroomPublicacion anuncio(ContextoClase ctx, Long publicacionId) {
        ClassroomPublicacion pub = publicacion(ctx, publicacionId);
        if (pub.getTipo() != TipoPublicacion.ANUNCIO) {
            throw new IllegalArgumentException("Anuncio no encontrado");
        }
        return pub;
    }

    private void exigirParticipante(ContextoClase ctx) {
        if (!ctx.getRol().isDocente() && !ctx.getRol().isEstudiante()) {
            throw new AccessDeniedException("Solo docentes y estudiantes de la clase pueden participar");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ResumenAnuncio meGusta(ContextoClase ctx, Long publicacionId, boolean activo) {
        exigirParticipante(ctx);
        anuncio(ctx, publicacionId);
        if (activo) {
            publicacionRepository.agregarMeGusta(publicacionId, ctx.getUsuario().getId());
        } else {
            publicacionRepository.quitarMeGusta(publicacionId, ctx.getUsuario().getId());
        }
        return publicacionRepository.resumenAnuncios(ctx.getClase().getId(), List.of(publicacionId), ctx.getUsuario())
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Anuncio no encontrado"));
    }

    public record LoteComentarios(ClassroomPublicacion anuncio, List<ClassroomComentario> comentarios, Long siguiente) {
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public LoteComentarios comentarios(ContextoClase ctx, Long publicacionId, Long antesDe) {
        ClassroomPublicacion pub = anuncio(ctx, publicacionId);
        var lote = comentarioRepository.findByPublicacionIdAndIdLessThanOrderByIdDesc(publicacionId,
                antesDe == null ? Long.MAX_VALUE : antesDe, LOTE_TABLON);
        List<ClassroomComentario> comentarios = lote.getContent();
        Long siguiente = lote.hasNext() ? comentarios.get(comentarios.size() - 1).getId() : null;
        return new LoteComentarios(pub, comentarios, siguiente);
    }

    public record CambioComentario(Long publicacionId, long total, ClassroomComentario nuevo) {
    }

    @Transactional(rollbackFor = Exception.class)
    public CambioComentario comentar(ContextoClase ctx, Long publicacionId, String contenido) {
        exigirParticipante(ctx);
        ClassroomPublicacion pub = anuncio(ctx, publicacionId);
        String texto = texto(contenido, 2000, "El comentario");
        if (texto == null) {
            throw new IllegalArgumentException("Escribe un comentario");
        }
        ClassroomComentario comentario = new ClassroomComentario();
        comentario.setPublicacion(pub);
        comentario.setAutor(ctx.getUsuario());
        comentario.setContenido(texto);
        comentarioRepository.save(comentario);
        return new CambioComentario(publicacionId, comentarioRepository.countByPublicacionId(publicacionId), comentario);
    }

    @Transactional(rollbackFor = Exception.class)
    public CambioComentario eliminarComentario(ContextoClase ctx, Long comentarioId) {
        exigirParticipante(ctx);
        ClassroomComentario comentario = comentarioRepository.findById(comentarioId)
                .filter(c -> c.getPublicacion().getClase().getId().equals(ctx.getClase().getId()))
                .filter(c -> c.getPublicacion().getTipo() == TipoPublicacion.ANUNCIO)
                .orElseThrow(() -> new IllegalArgumentException("Comentario no encontrado"));
        boolean esAutor = comentario.getAutor().getId().equals(ctx.getUsuario().getId());
        if (!esAutor && !ctx.getRol().isDocente()) {
            throw new AccessDeniedException("Solo el autor o el docente pueden eliminar este comentario");
        }
        Long publicacionId = comentario.getPublicacion().getId();
        comentarioRepository.delete(comentario);
        return new CambioComentario(publicacionId, comentarioRepository.countByPublicacionId(publicacionId), null);
    }

    // ── Tareas y entregas ─────────────────────────────────────────────────────

    /** Tarea de la clase. Si su componente se eliminó desde Gestión Académica, deja de ser calificable. */
    @Transactional(rollbackFor = Exception.class)
    public ClassroomPublicacion tarea(ContextoClase ctx, Long tareaId) {
        ClassroomPublicacion tarea = publicacion(ctx, tareaId);
        if (tarea.getTipo() != TipoPublicacion.TAREA) {
            throw new IllegalArgumentException("La publicación no es una tarea");
        }
        if (tarea.getComponenteId() != null && !componenteVigente(ctx, tarea)) {
            tarea.setComponenteId(null);
            tarea.setClaveComponente(null);
            publicacionRepository.save(tarea);
        }
        return tarea;
    }

    /** Vista de revisión (docente o supervisión): todos los estudiantes de la sección con su entrega y nota. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<FilaEntrega> filasEntrega(ContextoClase ctx, ClassroomPublicacion tarea) {
        Map<Long, ClassroomEntrega> entregas = entregaRepository.findByPublicacionId(tarea.getId()).stream()
                .collect(Collectors.toMap(e -> e.getEstudiante().getId(), Function.identity()));
        Map<Long, FilaNota> notas = notas(ctx, tarea);
        return estudiantes(ctx).stream()
                .map(est -> filaEntrega(est, entregas.get(est.getId()), notas.get(est.getId())))
                .toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public FilaEntrega revisionEntrega(ContextoClase ctx, ClassroomPublicacion tarea, Long estudianteId) {
        if (!ctx.getRol().isRevision() || !tarea.getClase().getId().equals(ctx.getClase().getId())) {
            throw new AccessDeniedException("No tienes acceso a esta revisión");
        }
        Usuario estudiante = estudianteDeClase(ctx, estudianteId);
        ClassroomEntrega entrega = entregaRepository.findByPublicacionIdAndEstudianteId(tarea.getId(), estudianteId)
                .orElse(null);
        return filaEntrega(estudiante, entrega, notas(ctx, tarea).get(estudianteId));
    }

    private FilaEntrega filaEntrega(Usuario estudiante, ClassroomEntrega entrega, FilaNota nota) {
        return new FilaEntrega(estudiante, entrega, nota != null ? nota.getPuntosObtenidos() : null,
                nota != null ? nota.getCalificacion() : null);
    }

    private Usuario estudianteDeClase(ContextoClase ctx, Long estudianteId) {
        return estudiantes(ctx).stream().filter(e -> e.getId().equals(estudianteId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("El estudiante no pertenece a esta clase"));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<ClassroomPublicacion> proximasEntregas(ContextoClase ctx) {
        List<ClassroomPublicacion> proximas = ctx.getRol().isEstudiante()
                ? proximasSinEntregar(ctx.getClase(), ctx.getUsuario().getId())
                : publicacionRepository.findByClaseIdAndTipoAndFechaEntregaAfterOrderByFechaEntregaAsc(
                        ctx.getClase().getId(), TipoPublicacion.TAREA, LocalDateTime.now());
        return proximas.stream().limit(5).toList();
    }

    /** Entregas del estudiante actual en la clase, por id de tarea. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, ClassroomEntrega> entregasPropias(ContextoClase ctx) {
        return entregaRepository.findByPublicacionClaseIdAndEstudianteId(ctx.getClase().getId(), ctx.getUsuario().getId())
                .stream()
                .collect(Collectors.toMap(e -> e.getPublicacion().getId(), Function.identity()));
    }

    /** Cantidad de entregas recibidas (sin revisar) por tarea, para la lista del docente. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, Long> entregasPorRevisar(ContextoClase ctx, Map<String, List<ClassroomPublicacion>> grupos) {
        Map<Long, Long> conteo = new HashMap<>();
        grupos.values().forEach(lista -> lista.forEach(tarea -> conteo.put(tarea.getId(),
                tarea.getEntregas().stream().filter(e -> e.getEstado() == EstadoEntrega.ENTREGADA).count())));
        return conteo;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ClassroomEntrega entregaPropia(ContextoClase ctx, ClassroomPublicacion tarea) {
        return entregaRepository.findByPublicacionIdAndEstudianteId(tarea.getId(), ctx.getUsuario().getId())
                .orElse(null);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public FilaNota notaPropia(ContextoClase ctx, ClassroomPublicacion tarea) {
        return notas(ctx, tarea).get(ctx.getUsuario().getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void entregar(ContextoClase ctx, Long tareaId, String texto, List<MultipartFile> archivos,
            Long entregaId, List<Long> quitarAdjuntos) throws IOException {
        exigirEstudiante(ctx);
        ClassroomPublicacion tarea = tarea(ctx, tareaId);
        ClassroomEntrega entrega = entregaRepository
                .findForUpdateByPublicacionIdAndEstudianteId(tarea.getId(), ctx.getUsuario().getId())
                .orElseGet(() -> nuevaEntrega(tarea, ctx.getUsuario()));
        if (entrega.getEstado() == EstadoEntrega.DEVUELTA) {
            throw new IllegalArgumentException("El docente ya revisó esta tarea");
        }
        if (entregaId != null) {
            if (!entregaId.equals(entrega.getId()) || entrega.getEstado() != EstadoEntrega.ENTREGADA) {
                throw new IllegalArgumentException("La entrega cambió. Vuelve a abrir la tarea.");
            }
        } else if (entrega.getEstado() == EstadoEntrega.ENTREGADA) {
            throw new IllegalArgumentException("Ya entregaste esta tarea. Usa «Modificar entrega» para cambiarla.");
        }
        String respuesta = texto(texto, 5000, "La respuesta");
        List<MultipartFile> nuevos = archivosValidos(archivos);
        List<ClassroomAdjunto> quitados = entregaId == null || quitarAdjuntos == null ? List.of()
                : entrega.getAdjuntos().stream().filter(a -> quitarAdjuntos.contains(a.getId())).toList();
        int cantidad = entrega.getAdjuntos().size() - quitados.size() + nuevos.size();
        if (cantidad > MAX_ADJUNTOS) {
            throw new IllegalArgumentException("Máximo " + MAX_ADJUNTOS + " archivos por entrega");
        }
        if (respuesta == null && cantidad == 0) {
            throw new IllegalArgumentException("Adjunta un archivo o escribe tu respuesta antes de entregar");
        }
        if (entregaId != null && nuevos.isEmpty() && quitados.isEmpty() && Objects.equals(respuesta, entrega.getTexto())) {
            throw new IllegalArgumentException("No hay cambios en tu entrega.");
        }
        entrega.getAdjuntos().removeAll(quitados);
        eliminarArchivosAlConfirmar(tarea, quitados);
        entrega.setTexto(respuesta);
        entrega.setEstado(EstadoEntrega.ENTREGADA);
        entrega.setFechaEntrega(LocalDateTime.now());
        entregaRepository.save(entrega);
        agregarAdjuntos(tarea, entrega.getAdjuntos(), a -> a.setEntrega(entrega), nuevos, List.of());
        entregaRepository.save(entrega);
    }

    @Transactional(rollbackFor = Exception.class)
    public void anularEntrega(ContextoClase ctx, Long tareaId) {
        exigirEstudiante(ctx);
        ClassroomEntrega entrega = entregaRepository.findForUpdateByPublicacionIdAndEstudianteId(tareaId, ctx.getUsuario().getId())
                .filter(e -> e.getPublicacion().getClase().getId().equals(ctx.getClase().getId()))
                .orElseThrow(() -> new IllegalArgumentException("No hay entrega que anular"));
        if (entrega.getEstado() != EstadoEntrega.ENTREGADA) {
            throw new IllegalArgumentException("Solo se puede anular una entrega que aún no ha sido revisada");
        }
        entrega.setEstado(EstadoEntrega.ASIGNADA);
        entrega.setFechaEntrega(null);
        entregaRepository.save(entrega);
    }

    /** Quita un archivo de la entrega propia mientras aún no está entregada. Devuelve la tarea. */
    @Transactional(rollbackFor = Exception.class)
    public Long quitarArchivoEntrega(ContextoClase ctx, Long adjuntoId) {
        exigirEstudiante(ctx);
        ClassroomAdjunto adjunto = adjuntoRepository.findEnDireccion(adjuntoId, ctx.getDireccionId())
                .filter(a -> a.getEntrega() != null)
                .orElseThrow(() -> new IllegalArgumentException("Archivo no encontrado"));
        ClassroomEntrega entrega = adjunto.getEntrega();
        if (!entrega.getEstudiante().getId().equals(ctx.getUsuario().getId())
                || !entrega.getPublicacion().getClase().getId().equals(ctx.getClase().getId())) {
            throw new AccessDeniedException("El archivo no es tuyo");
        }
        if (entrega.getEstado() != EstadoEntrega.ASIGNADA) {
            throw new IllegalArgumentException("Anula la entrega antes de quitar archivos");
        }
        entrega.getAdjuntos().remove(adjunto);
        entregaRepository.save(entrega);
        eliminarArchivosAlConfirmar(entrega.getPublicacion(), List.of(adjunto));
        return entrega.getPublicacion().getId();
    }

    /**
     * Califica (si la tarea es calificable) y devuelve el trabajo al estudiante. La nota se guarda
     * en el componente vinculado, igual que si se calificara desde Gestión Académica.
     */
    @Transactional(rollbackFor = Exception.class)
    public void calificar(ContextoClase ctx, Long tareaId, Long estudianteId, Integer puntos, String comentario,
            String marcas, String reparto) {
        exigirDocente(ctx);
        ClassroomPublicacion tarea = tarea(ctx, tareaId);
        Usuario estudiante = estudianteDeClase(ctx, estudianteId);
        String observacion = texto(comentario, 500, "El comentario");
        ClassroomEntrega entrega = entregaRepository.findForUpdateByPublicacionIdAndEstudianteId(tarea.getId(), estudiante.getId())
                .orElseGet(() -> nuevaEntrega(tarea, estudiante));
        puntos = aplicarMarcas(ctx, tarea, entrega, marcas, reparto, puntos);

        if (tarea.isCalificable()) {
            if (puntos == null) {
                throw new IllegalArgumentException("Indica los puntos obtenidos");
            }
            // "" en vez de null: registrarNota interpreta null como "conservar la observación anterior"
            componenteService.registrarNota(ctx.getDireccionId(), tarea.getComponenteId(), estudiante.getId(),
                    null, puntos, observacion != null ? observacion : "");
        }

        entrega.setEstado(EstadoEntrega.DEVUELTA);
        entrega.setFechaDevolucion(LocalDateTime.now());
        entrega.setComentarioDocente(observacion);
        entregaRepository.save(entrega);
    }

    // Las coordenadas son fracciones del ancho y alto visibles de la página, con origen arriba a la izquierda.
    private record Marca(String archivo, @JsonProperty(required = true) int pagina,
            @JsonProperty(required = true) double x, @JsonProperty(required = true) double y,
            String tipo, String comentario, Integer valor, Integer otorgados) {
        Marca {
            // Las revisiones anteriores valían un punto por marca.
            if ("/".equals(tipo)) tipo = "✓";
            if ("X".equals(tipo)) tipo = "✗";
            if (valor == null && otorgados == null) {
                valor = 1;
                otorgados = "✓".equals(tipo) ? 1 : 0;
            }
        }

        boolean puntajeValido() {
            if (valor == null || valor < 1 || otorgados == null || otorgados < 0 || otorgados > valor) return false;
            String resultado = otorgados == 0 ? "✗" : otorgados.equals(valor) ? "✓" : "◐";
            return resultado.equals(tipo);
        }
    }

    private Integer aplicarMarcas(ContextoClase ctx, ClassroomPublicacion tarea, ClassroomEntrega entrega,
            String datos, String distribucion, Integer puntosManuales) {
        try {
            Marca[] marcas = JSON_MARCAS.readValue(datos, Marca[].class);
            Map<String, Integer> reparto = JSON_MARCAS.readValue(distribucion, new TypeReference<>() {});
            if (marcas == null) throw new IllegalArgumentException("Faltan las marcas de revisión.");
            if (reparto == null) throw new IllegalArgumentException("Falta el reparto de puntos.");
            if (marcas.length == 0 && reparto.isEmpty()) {
                entrega.setMarcasRevision(null);
                entrega.getAdjuntos().forEach(a -> a.setPuntosAsignados(null));
                return puntosManuales;
            }
            if (!tarea.isCalificable() || entrega.getFechaEntrega() == null) {
                throw new IllegalArgumentException("Solo puedes marcar trabajos entregados de tareas con nota.");
            }
            Integer maximo = componenteRepository.findByIdAndDireccionId(tarea.getComponenteId(), ctx.getDireccionId())
                    .map(Componente::getPuntosTotales).orElse(null);
            if (maximo == null || marcas.length > maximo) {
                throw new IllegalArgumentException("Las marcas superan los puntos disponibles de la tarea.");
            }
            Map<String, ClassroomAdjunto> archivos = entrega.getAdjuntos().stream()
                    .filter(ClassroomAdjunto::isAnotable)
                    .collect(Collectors.toMap(a -> a.getId().toString(), Function.identity()));
            if (!reparto.isEmpty()) {
                if (!archivos.keySet().equals(reparto.keySet())) {
                    throw new IllegalArgumentException("Los archivos de la entrega cambiaron. Vuelve a abrir la revisión.");
                }
                if (reparto.values().stream().anyMatch(p -> p == null || p < 0)
                        || reparto.values().stream().mapToLong(Integer::longValue).sum() != maximo) {
                    throw new IllegalArgumentException("Distribuye los " + maximo + " puntos entre los archivos usando enteros desde cero.");
                }
            }
            Map<String, Integer> asignadosPorArchivo = new HashMap<>();
            int disponibles = maximo;
            int otorgados = 0;
            for (Marca marca : marcas) {
                ClassroomAdjunto archivo = marca == null ? null : archivos.get(marca.archivo());
                if (archivo == null || marca.pagina() < 1 || (marca.pagina() != 1 && !archivo.isPdfRevision())
                        || !Double.isFinite(marca.x()) || marca.x() < 0 || marca.x() > 1
                        || !Double.isFinite(marca.y()) || marca.y() < 0 || marca.y() > 1) {
                    throw new IllegalArgumentException("Revisa la posición y el archivo de cada marca.");
                }
                if (marca.comentario() == null || marca.comentario().length() > 500) {
                    throw new IllegalArgumentException("Cada comentario de marca admite hasta 500 caracteres.");
                }
                if (!marca.puntajeValido()) {
                    throw new IllegalArgumentException("Revisa el valor y los puntos otorgados en cada marca.");
                }
                if (marca.valor() > disponibles) {
                    throw new IllegalArgumentException("Las marcas superan los puntos disponibles de la tarea.");
                }
                disponibles -= marca.valor();
                if (!reparto.isEmpty() && asignadosPorArchivo.merge(marca.archivo(), marca.valor(), Integer::sum)
                        > reparto.get(marca.archivo())) {
                    throw new IllegalArgumentException("Las marcas superan los puntos asignados a un archivo.");
                }
                otorgados += marca.otorgados();
            }
            archivos.forEach((id, archivo) -> archivo.setPuntosAsignados(reparto.get(id)));
            entrega.setMarcasRevision(marcas.length == 0 ? null : JSON_MARCAS.writeValueAsString(marcas));
            return marcas.length == 0 ? puntosManuales : otorgados;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudieron leer las marcas de revisión.", e);
        }
    }

    // ── Adjuntos ──────────────────────────────────────────────────────────────

    /** Adjunto descargable por el usuario: debe pertenecer a la clase y, si es de una entrega, ser suya o docente. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ClassroomAdjunto adjuntoParaDescarga(Long direccionId, Long adjuntoId, Long usuarioId, Set<String> roles) {
        ClassroomAdjunto adjunto = adjuntoRepository.findEnDireccion(adjuntoId, direccionId)
                .filter(a -> !a.isEnlace())
                .orElseThrow(() -> new IllegalArgumentException("Archivo no encontrado"));
        ClassroomClase clase = adjunto.getPublicacion() != null
                ? adjunto.getPublicacion().getClase()
                : adjunto.getEntrega().getPublicacion().getClase();
        ContextoClase ctx = contexto(direccionId, clase.getId(), usuarioId, roles);
        if (adjunto.getEntrega() != null && !ctx.getRol().isRevision()
                && !(ctx.getRol().isEstudiante() && adjunto.getEntrega().getEstudiante().getId().equals(usuarioId))) {
            throw new AccessDeniedException("No tienes acceso a este archivo");
        }
        return adjunto;
    }

    public Path rutaFisica(ClassroomAdjunto adjunto) {
        return almacenamientoService.resolver(adjunto.getRuta());
    }

    // El adjunto ya se autorizó en adjuntoParaDescarga. No mantener una transacción durante la conversión.
    @Transactional(propagation = Propagation.NOT_SUPPORTED, readOnly = true, rollbackFor = Exception.class)
    public Optional<InputStream> abrirParaRevision(ClassroomAdjunto adjunto) {
        String prefijo = prefijoPublicacion(adjunto.getEntrega().getPublicacion());
        if (adjunto.isOfficeRevision()) return pdfService.abrir(pdfService.documento(adjunto, prefijo));
        return almacen.abrir(adjunto.getClaveR2(), prefijo);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public URI firmarDescarga(ClassroomAdjunto adjunto, String disposicion) {
        ClassroomPublicacion pub = adjunto.getPublicacion() != null
                ? adjunto.getPublicacion() : adjunto.getEntrega().getPublicacion();
        return URI.create(almacen.firmarLectura(adjunto.getClaveR2(), disposicion, prefijoPublicacion(pub)));
    }

    // ── Internos ──────────────────────────────────────────────────────────────

    private record Grupo(Materia materia, NivelAcademico nivel, List<Usuario> docentes) {
    }

    /**
     * Grupos (materia + sección, con sus docentes) del horario del período activo. Si ese período
     * aún no tiene horario, se usa todo el horario de la dirección para no dejar el Classroom vacío.
     */
    private List<Grupo> gruposHorario(Long direccionId) {
        PeriodoAcademico periodo = componenteService.obtenerPeriodoActivoOpcional(direccionId);
        List<Object[]> filas = periodo != null
                ? horarioRepository.findGruposByDireccionIdAndPeriodoId(direccionId, periodo.getId())
                : List.of();
        if (filas.isEmpty()) {
            filas = horarioRepository.findGruposByDireccionId(direccionId);
        }
        Map<String, Grupo> grupos = new LinkedHashMap<>();
        for (Object[] fila : filas) {
            Materia materia = (Materia) fila[0];
            NivelAcademico nivel = (NivelAcademico) fila[1];
            Usuario docente = (Usuario) fila[2];
            if (!Boolean.TRUE.equals(materia.getActivo()) || !Boolean.TRUE.equals(nivel.getActivo())) {
                continue;
            }
            List<Usuario> docentes = grupos.computeIfAbsent(materia.getId() + "-" + nivel.getId(),
                    k -> new Grupo(materia, nivel, new ArrayList<>())).docentes();
            if (docentes.stream().noneMatch(d -> d.getId().equals(docente.getId()))) {
                docentes.add(docente);
            }
        }
        return grupos.values().stream()
                .sorted(Comparator.comparing((Grupo g) -> g.nivel().getGrado())
                        .thenComparing(g -> g.nivel().getSeccion())
                        .thenComparing(g -> g.materia().getNombre(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    // El que imparte la clase es DOCENTE aunque además sea admin; la supervisión es para quien no la imparte.
    private RolClase rolEn(Long direccionId, Long periodoId, Long nivelId, Long materiaId, List<Usuario> docentes,
            Usuario usuario, Set<String> roles) {
        if (docentes.stream().anyMatch(d -> d.getId().equals(usuario.getId()))) {
            return RolClase.DOCENTE;
        }
        if (roles.stream().anyMatch(ROLES_SUPERVISION::contains)) {
            return RolClase.SUPERVISOR;
        }
        if (roles.contains("ROLE_ESTUDIANTE") && Boolean.TRUE.equals(usuario.getActivo())
                && usuario.getNivelAcademico() != null && usuario.getNivelAcademico().getId().equals(nivelId)
                && subgrupoService.asiste(usuario.getId(), direccionId, periodoId, nivelId, materiaId)) {
            return RolClase.ESTUDIANTE;
        }
        if (roles.contains("ROLE_PADRE") && hijoAsiste(usuario.getId(), direccionId, periodoId, nivelId, materiaId)) {
            return RolClase.PADRE;
        }
        return null;
    }

    private boolean hijoAsiste(Long padreId, Long direccionId, Long periodoId, Long nivelId, Long materiaId) {
        for (Usuario hijo : usuarioRepository.findEstudiantesByPadreId(padreId)) {
            if (!Boolean.TRUE.equals(hijo.getActivo()) || hijo.getNivelAcademico() == null
                    || !nivelId.equals(hijo.getNivelAcademico().getId())) {
                continue;
            }
            if (subgrupoService.asiste(hijo.getId(), direccionId, periodoId, nivelId, materiaId)) {
                return true;
            }
        }
        return false;
    }

    private Long periodoId(Long direccionId) {
        PeriodoAcademico periodo = componenteService.obtenerPeriodoActivoOpcional(direccionId);
        return periodo == null ? null : periodo.getId();
    }

    private ClassroomClase asegurarClase(Long direccionId, Grupo grupo) {
        return claseRepository.findByDireccionIdAndMateriaIdAndNivelId(direccionId, grupo.materia().getId(),
                grupo.nivel().getId()).orElseGet(() -> {
                    ClassroomClase clase = new ClassroomClase();
                    clase.setDireccion(grupo.nivel().getDireccion());
                    clase.setMateria(grupo.materia());
                    clase.setNivel(grupo.nivel());
                    return claseRepository.save(clase);
                });
    }

    private List<ClassroomPublicacion> proximasSinEntregar(ClassroomClase clase, Long estudianteId) {
        Set<Long> entregadas = entregaRepository.findByPublicacionClaseIdAndEstudianteId(clase.getId(), estudianteId)
                .stream()
                .filter(e -> e.getEstado() != EstadoEntrega.ASIGNADA)
                .map(e -> e.getPublicacion().getId())
                .collect(Collectors.toSet());
        return publicacionRepository.findByClaseIdAndTipoAndFechaEntregaAfterOrderByFechaEntregaAsc(clase.getId(),
                TipoPublicacion.TAREA, LocalDateTime.now()).stream()
                .filter(p -> !entregadas.contains(p.getId()))
                .limit(3)
                .toList();
    }

    /**
     * Crea, actualiza o quita el componente de evaluación de una tarea según el rubro elegido.
     * Cambiar de rubro o dejar de calificar solo se permite si aún no hay notas (lo valida
     * ComponenteService.eliminar), y los porcentajes pasan por las mismas reglas de Gestión Académica.
     */
    private void sincronizarComponente(ContextoClase ctx, ClassroomPublicacion tarea, ClaveComponente clave,
            Integer porcentaje) {
        Long direccionId = ctx.getDireccionId();
        Long existenteId = componenteVigente(ctx, tarea) ? tarea.getComponenteId() : null;

        if (clave == null) {
            if (existenteId != null) {
                componenteService.eliminar(direccionId, existenteId);
            }
            tarea.setComponenteId(null);
            tarea.setClaveComponente(null);
            return;
        }
        if (tarea.getFechaEntrega() == null) {
            throw new IllegalArgumentException("Una tarea calificable necesita fecha de entrega");
        }
        if (tarea.getPuntosTotales() == null) {
            throw new IllegalArgumentException("Una tarea calificable necesita puntos totales");
        }
        if (existenteId != null && tarea.getClaveComponente() != clave) {
            componenteService.eliminar(direccionId, existenteId);
            existenteId = null;
        }

        Componente datos = new Componente();
        datos.setId(existenteId);
        datos.setTitulo(tarea.getTitulo());
        String contenido = tarea.getContenido();
        datos.setDescripcion(contenido != null && contenido.length() > 1000 ? contenido.substring(0, 1000) : contenido);
        datos.setFecha(tarea.getFechaEntrega().toLocalDate());
        datos.setPuntosTotales(tarea.getPuntosTotales());
        datos.setPorcentaje(porcentaje);
        Componente guardado = componenteService.guardar(direccionId, clave, ctx.getClase().getNivel().getId(),
                ctx.getClase().getMateria().getId(), datos);
        tarea.setComponenteId(guardado.getId());
        tarea.setClaveComponente(clave);
        publicacionRepository.save(tarea);
    }

    private boolean componenteVigente(ContextoClase ctx, ClassroomPublicacion pub) {
        return pub.getComponenteId() != null
                && componenteRepository.findByIdAndDireccionId(pub.getComponenteId(), ctx.getDireccionId()).isPresent();
    }

    // Sin período activo no hay notas visibles (las de TAREA/COTIDIANO se leen del período activo).
    private Map<Long, FilaNota> notas(ContextoClase ctx, ClassroomPublicacion tarea) {
        if (!tarea.isCalificable()) {
            return Map.of();
        }
        try {
            return componenteService.listarNotas(ctx.getDireccionId(), tarea.getComponenteId()).stream()
                    .filter(n -> n.getCalificacion() != null)
                    .collect(Collectors.toMap(n -> n.getEstudiante().getId(), Function.identity()));
        } catch (IllegalArgumentException e) {
            return Map.of();
        }
    }

    private ClassroomEntrega nuevaEntrega(ClassroomPublicacion tarea, Usuario estudiante) {
        ClassroomEntrega entrega = new ClassroomEntrega();
        entrega.setPublicacion(tarea);
        entrega.setEstudiante(estudiante);
        return entrega;
    }

    private void agregarAdjuntos(ClassroomPublicacion pub, List<ClassroomAdjunto> destino,
            Consumer<ClassroomAdjunto> vincular, List<MultipartFile> archivos, List<String> enlaces)
            throws IOException {
        for (MultipartFile archivo : archivos) {
            String nombre = archivo.getOriginalFilename() != null ? archivo.getOriginalFilename() : "archivo";
            nombre = nombre.substring(Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\')) + 1);
            nombre = DisposicionContenido.limpiar(nombre);
            ClassroomAdjunto adjunto = new ClassroomAdjunto();
            adjunto.setNombre(nombre.length() > 255 ? nombre.substring(0, 255) : nombre);
            adjunto.setTamanoBytes(archivo.getSize());
            if (pub.getTipo() == TipoPublicacion.TAREA || pub.getTipo() == TipoPublicacion.ANUNCIO) {
                adjunto.setClaveR2(subirAdjuntoR2(pub, archivo, adjunto.getNombre()));
            } else {
                ClassroomClase clase = pub.getClase();
                String ruta = almacenamientoService.guardar(archivo, clase.getDireccion(), "classroom",
                        String.valueOf(clase.getId()));
                alRevertir(() -> almacenamientoService.eliminar(ruta));
                adjunto.setRuta(ruta);
            }
            int punto = nombre.lastIndexOf('.');
            if (punto > 0 && nombre.length() - punto <= 20) {
                adjunto.setExtension(nombre.substring(punto + 1).toUpperCase());
            }
            vincular.accept(adjunto);
            destino.add(adjunto);
            if (adjunto.isOfficeRevision()) {
                var documento = pdfService.documento(adjunto, prefijoPublicacion(pub));
                alConfirmar(() -> pdfService.preparar(documento));
            }
        }
        for (String url : enlaces) {
            ClassroomAdjunto adjunto = new ClassroomAdjunto();
            adjunto.setNombre(url.length() > 255 ? url.substring(0, 255) : url);
            adjunto.setUrl(url);
            vincular.accept(adjunto);
            destino.add(adjunto);
        }
    }

    // El explorador solo indexa NubeNodo. Estos objetos pertenecen exclusivamente a ClassroomAdjunto.
    private static String prefijoPublicacion(ClassroomPublicacion pub) {
        ClassroomClase clase = pub.getClase();
        String carpeta = switch (pub.getTipo()) {
            case ANUNCIO -> "anuncios";
            case TAREA -> "tareas";
            case MATERIAL -> "materiales";
        };
        return AlmacenObjetos.prefijoDireccion(clase.getDireccion()) + "/classroom/" + clase.getId()
                + "/" + carpeta + "/" + pub.getId();
    }

    private String subirAdjuntoR2(ClassroomPublicacion pub, MultipartFile archivo, String nombre) throws IOException {
        if (!almacen.configurado()) {
            throw new IllegalArgumentException("El almacenamiento de Classroom en Cloudflare R2 no está configurado.");
        }
        String prefijo = prefijoPublicacion(pub);
        String clave = prefijo + "/" + UUID.randomUUID();
        String tipo = MediaTypeFactory.getMediaType(nombre).orElse(MediaType.APPLICATION_OCTET_STREAM).toString();
        Path temporal = Files.createTempFile("nexa-classroom-", ".tmp");
        try {
            archivo.transferTo(temporal);
            alRevertir(() -> borrarObjeto(clave, prefijo));
            almacen.subir(clave, temporal, tipo, prefijo);
            return clave;
        } catch (IllegalStateException e) {
            throw new IllegalArgumentException("No se pudo subir el archivo a Cloudflare R2. Vuelve a intentarlo.", e);
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    private void borrarObjeto(String clave, String prefijo) {
        try {
            almacen.borrar(clave, prefijo);
        } catch (IllegalStateException | IllegalArgumentException e) {
            log.warn("No se pudo eliminar el adjunto de Classroom en R2: {}", clave, e);
        }
    }

    private List<MultipartFile> archivosValidos(List<MultipartFile> archivos) {
        if (archivos == null) {
            return List.of();
        }
        List<MultipartFile> validos = archivos.stream().filter(a -> a != null && !a.isEmpty()).toList();
        if (validos.size() > MAX_ADJUNTOS) {
            throw new IllegalArgumentException("Máximo " + MAX_ADJUNTOS + " archivos a la vez");
        }
        return validos;
    }

    // Un enlace por línea. Se fuerza http(s) para que no se cuelen esquemas como javascript:.
    private List<String> enlaces(String texto) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        List<String> enlaces = new ArrayList<>();
        for (String linea : texto.split("\\R")) {
            String url = linea.trim();
            if (url.isEmpty()) {
                continue;
            }
            if (!url.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) {
                url = "https://" + url;
            }
            try {
                URI uri = URI.create(url);
                if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null || uri.getUserInfo() != null || url.length() > 1000) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Revisa los enlaces. Usa direcciones HTTP o HTTPS de hasta 1000 caracteres.");
            }
            if (!enlaces.contains(url)) {
                enlaces.add(url);
            }
            if (enlaces.size() > MAX_ADJUNTOS) {
                throw new IllegalArgumentException("Máximo " + MAX_ADJUNTOS + " adjuntos por publicación");
            }
        }
        return enlaces;
    }

    private void eliminarArchivosAlConfirmar(ClassroomPublicacion pub, List<ClassroomAdjunto> adjuntos) {
        List<String> rutas = adjuntos.stream().map(ClassroomAdjunto::getRuta).filter(r -> r != null).toList();
        List<String> claves = adjuntos.stream().map(ClassroomAdjunto::getClaveR2).filter(c -> c != null).toList();
        if (rutas.isEmpty() && claves.isEmpty()) {
            return;
        }
        String prefijo = claves.isEmpty() ? null : prefijoPublicacion(pub);
        var documentos = adjuntos.stream().filter(ClassroomAdjunto::isOfficeRevision)
                .map(a -> pdfService.documento(a, prefijo)).toList();
        alConfirmar(() -> {
            claves.forEach(clave -> borrarObjeto(clave, prefijo));
            rutas.forEach(almacenamientoService::eliminar);
            documentos.forEach(pdfService::eliminar);
        });
    }

    private void alConfirmar(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }

    private void alRevertir(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        accion.run();
                    }
                }
            });
        }
    }

    private void exigirDocente(ContextoClase ctx) {
        if (!ctx.getRol().isDocente()) {
            throw new AccessDeniedException("Solo el docente de la clase puede hacer esto");
        }
    }

    private void exigirEstudiante(ContextoClase ctx) {
        if (!ctx.getRol().isEstudiante()) {
            throw new AccessDeniedException("Solo los estudiantes de la clase pueden entregar tareas");
        }
    }

    private Usuario usuario(Long usuarioId) {
        return usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
    }

    private static String nombres(List<Usuario> usuarios) {
        return usuarios.stream().map(Usuario::getNombre).collect(Collectors.joining(", "));
    }

    private static String texto(String valor, int maximo, String campo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.length() > maximo) {
            throw new IllegalArgumentException(campo + " no puede superar " + maximo + " caracteres");
        }
        return limpio;
    }

    /** Datos del formulario de publicación (anuncio, tarea o material). */
    public record DatosPublicacion(String titulo, String contenido, String tema, String rubrica, LocalDateTime fechaEntrega,
            Integer puntosTotales, ClaveComponente claveComponente, Integer porcentaje,
            List<MultipartFile> archivos, String enlaces, List<Long> quitarAdjuntos) {
    }
}
