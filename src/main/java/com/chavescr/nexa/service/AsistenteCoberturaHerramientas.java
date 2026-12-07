package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.FilaBitacora;
import com.chavescr.nexa.dto.FilaIncidenteConducta;
import com.chavescr.nexa.dto.PanelIncidenteConducta;
import com.chavescr.nexa.entity.Aula;
import com.chavescr.nexa.entity.CicloEducativo;
import com.chavescr.nexa.entity.ContactoExterno;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.EscalaNotas;
import com.chavescr.nexa.entity.IncidenteConducta.TipoIncidente;
import com.chavescr.nexa.entity.Institucion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.ModuloSistema;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Notificacion;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.RegistroAcceso;
import com.chavescr.nexa.entity.RegistroAsistencia;
import com.chavescr.nexa.entity.Usuario;

/**
 * Cobertura complementaria de lectura del asistente, alineada con la matriz real de SecurityConfig:
 * estructura académica, asignaciones docentes, incidentes generales de conducta, envíos de notas,
 * matrículas, asistencia del personal, contactos externos, bitácora, notificaciones propias y
 * vistas de plataforma para System Config.
 */
@Service
public class AsistenteCoberturaHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_FILAS = 40;

    private final ConfiguracionAcademicaService configuracionAcademicaService;
    private final GestionAcademicaService gestionAcademicaService;
    private final DashboardService dashboardService;
    private final EscalaNotasService escalaNotasService;
    private final DocenteGuiaService docenteGuiaService;
    private final DocenteMateriaService docenteMateriaService;
    private final IncidenteConductaService incidenteConductaService;
    private final EnvioNotasDocenteService envioNotasDocenteService;
    private final MatriculaEstudianteService matriculaEstudianteService;
    private final RegistroAsistenciaService registroAsistenciaService;
    private final ContactoExternoService contactoExternoService;
    private final BitacoraService bitacoraService;
    private final NotificacionService notificacionService;
    private final InstitucionService institucionService;
    private final DireccionService direccionService;
    private final RegistroAccesoService registroAccesoService;

    public AsistenteCoberturaHerramientas(ConfiguracionAcademicaService configuracionAcademicaService,
            GestionAcademicaService gestionAcademicaService, DashboardService dashboardService,
            EscalaNotasService escalaNotasService,
            DocenteGuiaService docenteGuiaService, DocenteMateriaService docenteMateriaService,
            IncidenteConductaService incidenteConductaService, EnvioNotasDocenteService envioNotasDocenteService,
            MatriculaEstudianteService matriculaEstudianteService, RegistroAsistenciaService registroAsistenciaService,
            ContactoExternoService contactoExternoService, BitacoraService bitacoraService,
            NotificacionService notificacionService, InstitucionService institucionService,
            DireccionService direccionService, RegistroAccesoService registroAccesoService) {
        this.configuracionAcademicaService = configuracionAcademicaService;
        this.gestionAcademicaService = gestionAcademicaService;
        this.dashboardService = dashboardService;
        this.escalaNotasService = escalaNotasService;
        this.docenteGuiaService = docenteGuiaService;
        this.docenteMateriaService = docenteMateriaService;
        this.incidenteConductaService = incidenteConductaService;
        this.envioNotasDocenteService = envioNotasDocenteService;
        this.matriculaEstudianteService = matriculaEstudianteService;
        this.registroAsistenciaService = registroAsistenciaService;
        this.contactoExternoService = contactoExternoService;
        this.bitacoraService = bitacoraService;
        this.notificacionService = notificacionService;
        this.institucionService = institucionService;
        this.direccionService = direccionService;
        this.registroAccesoService = registroAccesoService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(
                estructuraAcademica(),
                docentesYAsignaciones(),
                incidentesDeConducta(),
                envioDeNotasPendientes(),
                matriculas(),
                asistenciaDelPersonal(),
                contactosExternos(),
                bitacoraDireccion(),
                misNotificaciones(),
                institucionesYDirecciones(),
                accesosRecientes());
    }

    private HerramientaAsistente estructuraAcademica() {
        return AsistenteApoyo.lectura("estructura_academica",
                "Catálogo académico de la dirección: períodos (con su periodo_id y fechas), secciones (con su grado, "
                        + "ciclo y cantidad total de estudiantes activos en cada sección), materias (indicando cuáles "
                        + "son materias especiales), escalas de aprobación por ciclo y aulas (aulas solo para "
                        + "administración/dirección). Úsala para saber cuántos estudiantes hay por sección/grado/ciclo, "
                        + "qué períodos existen o qué secciones, aulas y materias especiales hay.",
                Map.of(
                        "tipo", AsistenteApoyo.prop("string",
                                "todo, periodos, secciones, materias, escalas o aulas. Sin indicarlo, todo."),
                        "grado", AsistenteApoyo.prop("integer",
                                "Filtro opcional por número de grado para secciones, por ejemplo 10."),
                        "ciclo", AsistenteApoyo.prop("string",
                                "Filtro opcional por ciclo para secciones, por ejemplo primer, segundo, tercer o cuarto.")),
                List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    String tipo = AsistenteApoyo.texto(entrada.get("tipo"));
                    String filtro = tipo == null ? "todo" : AsistenteApoyo.normalizar(tipo);
                    Integer gradoFiltro = AsistenteApoyo.entero(entrada.get("grado"));
                    String cicloTexto = AsistenteApoyo.texto(entrada.get("ciclo"));
                    String cicloFiltro = cicloTexto == null ? null : AsistenteApoyo.normalizar(cicloTexto);
                    boolean todo = "todo".equals(filtro) && gradoFiltro == null && cicloFiltro == null;
                    Map<String, Object> res = new LinkedHashMap<>();

                    if (todo || filtro.contains("periodo")) {
                        List<Map<String, Object>> periodos = configuracionAcademicaService
                                .listarPeriodos(ctx.direccionId()).stream()
                                .map(p -> AsistenteApoyo.mapa(
                                        "id", p.getId(),
                                        "codigo", p.getCodigo(),
                                        "descripcion", p.getDescripcion(),
                                        "anio", p.getAnio(),
                                        "inicio", p.getFechaInicio(),
                                        "fin", p.getFechaFin(),
                                        "activo", Boolean.TRUE.equals(p.getActivo())))
                                .toList();
                        res.put("periodos", periodos);
                    }

                    if (todo || filtro.contains("seccion") || filtro.contains("nivel")
                            || gradoFiltro != null || cicloFiltro != null) {
                        List<NivelAcademico> niveles = ctx.esGestionEscolar()
                                ? configuracionAcademicaService.listarNivelesActivos(ctx.direccionId())
                                : gestionAcademicaService.secciones(ctx.direccionId(), ctx.usuarioId());
                        Map<Long, Integer> conteoPorNivel = new LinkedHashMap<>();
                        for (Usuario est : dashboardService.estudiantesActivosConNivel(ctx.direccionId(), null)) {
                            if (est.getNivelAcademico() != null) {
                                conteoPorNivel.merge(est.getNivelAcademico().getId(), 1, Integer::sum);
                            }
                        }
                        List<NivelAcademico> filtrados = niveles.stream()
                                .filter(n -> gradoFiltro == null || gradoFiltro.equals(n.getGrado()))
                                .filter(n -> cicloFiltro == null || (n.getCicloEfectivo() != null
                                        && AsistenteApoyo.normalizar(n.getCicloEfectivo().getEtiqueta()).contains(cicloFiltro)))
                                .toList();
                        Map<String, Integer> totalesPorCiclo = new LinkedHashMap<>();
                        int totalEstudiantes = 0;
                        List<Map<String, Object>> secciones = new ArrayList<>(filtrados.size());
                        for (NivelAcademico n : filtrados) {
                            String cicloEtiqueta = n.getCicloEfectivo() == null ? "Sin ciclo" : n.getCicloEfectivo().getEtiqueta();
                            int cantidad = conteoPorNivel.getOrDefault(n.getId(), 0);
                            totalEstudiantes += cantidad;
                            totalesPorCiclo.merge(cicloEtiqueta, cantidad, Integer::sum);
                            secciones.add(AsistenteApoyo.mapa(
                                    "grado", n.getGrado(),
                                    "seccion", AsistenteApoyo.seccionDe(n),
                                    "ciclo", cicloEtiqueta,
                                    "estudiantes", cantidad));
                        }
                        res.put("total_estudiantes", totalEstudiantes);
                        res.put("totales_por_ciclo", totalesPorCiclo);
                        res.put("secciones", secciones);
                    }

                    if (todo || filtro.contains("materia")) {
                        List<Materia> materiasLista = ctx.esGestionEscolar()
                                ? configuracionAcademicaService.listarMateriasActivas(ctx.direccionId())
                                : gestionAcademicaService.materias(ctx.direccionId(), ctx.usuarioId());
                        List<Map<String, Object>> materias = materiasLista.stream()
                                .map(m -> AsistenteApoyo.mapa(
                                        "nombre", m.getNombre(),
                                        "area", m.getArea(),
                                        "tipo", m.getTipo(),
                                        "especial", Boolean.TRUE.equals(m.getEspecial())))
                                .toList();
                        res.put("materias", materias);
                    }

                    if (todo || filtro.contains("escala")) {
                        List<Map<String, Object>> escalas = new ArrayList<>();
                        for (CicloEducativo ciclo : CicloEducativo.values()) {
                            EscalaNotas escala = escalaNotasService.obtener(ctx.direccionId(), ciclo);
                            if (escala != null) {
                                escalas.add(AsistenteApoyo.mapa(
                                        "ciclo", ciclo.getEtiqueta(),
                                        "nota_minima", escala.getNotaMinima(),
                                        "nota_maxima", escala.getNotaMaxima(),
                                        "nota_aprobacion", escala.getNotaAprobacion()));
                            }
                        }
                        res.put("escalas_de_notas", escalas);
                    }

                    if ((todo || filtro.contains("aula")) && ctx.esGestionEscolar()) {
                        List<Map<String, Object>> aulas = configuracionAcademicaService
                                .listarAulasActivas(ctx.direccionId()).stream()
                                .limit(MAX_FILAS)
                                .map(this::mapearAula)
                                .toList();
                        res.put("aulas", aulas);
                    }
                    return res;
                });
    }

    private Map<String, Object> mapearAula(Aula aula) {
        return AsistenteApoyo.mapa(
                "nombre", aula.getNombre(),
                "tipo", aula.getTipo(),
                "capacidad", aula.getCapacidad(),
                "ubicacion", aula.getUbicacion(),
                "compartido", Boolean.TRUE.equals(aula.getCompartido()));
    }

    private HerramientaAsistente docentesYAsignaciones() {
        return AsistenteApoyo.lectura("docentes_y_asignaciones",
                "Docentes de la dirección con las materias que imparten y las secciones donde son profesores guía. "
                        + "Administración y dirección ven todos los docentes y pueden filtrar por nombre, sección guía o materia; "
                        + "el docente ve solo sus propias materias y secciones guía.",
                Map.of(
                        "nombre", AsistenteApoyo.prop("string", "Parte del nombre del docente."),
                        "seccion", AsistenteApoyo.prop("string", "Sección guía, por ejemplo 8-2 o 1-A."),
                        "materia", AsistenteApoyo.prop("string", "Nombre o parte del nombre de una materia.")),
                List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    if (!ctx.esGestionEscolar()) {
                        List<String> materias = docenteMateriaService.listarMaterias(ctx.direccionId(), ctx.usuarioId())
                                .stream().map(Materia::getNombre).toList();
                        List<String> guias = docenteGuiaService.listarSecciones(ctx.direccionId(), ctx.usuarioId())
                                .stream().map(AsistenteApoyo::seccionDe).toList();
                        return AsistenteApoyo.mapa("docentes", List.of(AsistenteApoyo.mapa(
                                "nombre", ctx.nombre(),
                                "materias", materias,
                                "secciones_guia", guias)));
                    }

                    String filtroNombre = AsistenteApoyo.texto(entrada.get("nombre"));
                    String filtroSeccion = AsistenteApoyo.texto(entrada.get("seccion"));
                    String filtroMateria = AsistenteApoyo.texto(entrada.get("materia"));
                    String nombreNorm = filtroNombre == null ? null : AsistenteApoyo.normalizar(filtroNombre);
                    String seccionNorm = filtroSeccion == null ? null : filtroSeccion.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
                    String materiaNorm = filtroMateria == null ? null : AsistenteApoyo.normalizar(filtroMateria);

                    Map<Long, List<Materia>> materiasPorDocente = docenteMateriaService.mapearPorDocente(ctx.direccionId());
                    Map<Long, List<NivelAcademico>> guiasPorDocente = docenteGuiaService.mapearPorDocente(ctx.direccionId());

                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Usuario docente : configuracionAcademicaService.listarDocentes(ctx.direccionId())) {
                        if (nombreNorm != null && (docente.getNombre() == null
                                || !AsistenteApoyo.normalizar(docente.getNombre()).contains(nombreNorm))) {
                            continue;
                        }
                        List<String> materias = materiasPorDocente.getOrDefault(docente.getId(), List.of()).stream()
                                .map(Materia::getNombre).toList();
                        List<String> guias = guiasPorDocente.getOrDefault(docente.getId(), List.of()).stream()
                                .map(AsistenteApoyo::seccionDe).toList();
                        if (seccionNorm != null && guias.stream()
                                .noneMatch(s -> s.replaceAll("\\s+", "").toUpperCase(Locale.ROOT).equals(seccionNorm))) {
                            continue;
                        }
                        if (materiaNorm != null && materias.stream()
                                .noneMatch(m -> AsistenteApoyo.normalizar(m).contains(materiaNorm))) {
                            continue;
                        }
                        if (filas.size() < MAX_FILAS) {
                            filas.add(AsistenteApoyo.mapa(
                                    "id", docente.getId(),
                                    "nombre", docente.getNombre(),
                                    "materias", materias,
                                    "secciones_guia", guias));
                        }
                    }
                    return AsistenteApoyo.mapa("docentes", filas);
                });
    }

    private HerramientaAsistente incidentesDeConducta() {
        return AsistenteApoyo.lectura("incidentes_de_conducta",
                "Boletas y llamadas de atención registradas en el período, sin necesidad de conocer el estudiante_id. "
                        + "Administración y dirección ven toda la dirección; el docente solo las secciones que le corresponden en Conducta.",
                Map.of(
                        "tipo", AsistenteApoyo.prop("string", "boletas, llamadas o todos. Sin indicarlo, todos."),
                        "seccion", AsistenteApoyo.prop("string", "Sección opcional, por ejemplo 8-2."),
                        "estado", AsistenteApoyo.prop("string", "Filtro opcional por estado (pendiente, resuelto, apelado)."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Id del período. Sin indicarlo, el vigente.")),
                List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    String tipoTxt = AsistenteApoyo.texto(entrada.get("tipo"));
                    String tipoNorm = tipoTxt == null ? "todos" : AsistenteApoyo.normalizar(tipoTxt);
                    List<TipoIncidente> tipos = new ArrayList<>();
                    if (tipoNorm.contains("boleta")) {
                        tipos.add(TipoIncidente.BOLETA);
                    } else if (tipoNorm.contains("llamada")) {
                        tipos.add(TipoIncidente.LLAMADA_ATENCION);
                    } else {
                        tipos.add(TipoIncidente.BOLETA);
                        tipos.add(TipoIncidente.LLAMADA_ATENCION);
                    }

                    Long periodoId = AsistenteApoyo.numero(entrada.get("periodo_id"));
                    Long docenteId = AsistenteApoyo.docenteSiNoEsDireccion(ctx);
                    Long nivelId = null;
                    Integer grado = null;
                    String seccion = AsistenteApoyo.texto(entrada.get("seccion"));
                    if (seccion != null) {
                        List<NivelAcademico> visibles = ctx.esGestionEscolar()
                                ? configuracionAcademicaService.listarNivelesActivos(ctx.direccionId())
                                : gestionAcademicaService.secciones(ctx.direccionId(), ctx.usuarioId());
                        NivelAcademico nivel = AsistenteApoyo.nivelPorSeccion(visibles, seccion);
                        nivelId = nivel.getId();
                        grado = nivel.getGrado();
                    }

                    String estadoFiltro = AsistenteApoyo.texto(entrada.get("estado"));
                    String estadoNorm = estadoFiltro == null ? null : AsistenteApoyo.normalizar(estadoFiltro);

                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (TipoIncidente tipo : tipos) {
                        PanelIncidenteConducta panel = incidenteConductaService.cargarPanel(
                                tipo, ctx.direccionId(), periodoId, grado, nivelId, docenteId);
                        for (FilaIncidenteConducta fila : panel.getFilas()) {
                            if (estadoNorm != null && (fila.getEstadoLabel() == null
                                    || !AsistenteApoyo.normalizar(fila.getEstadoLabel()).contains(estadoNorm))) {
                                continue;
                            }
                            if (filas.size() >= MAX_FILAS) {
                                break;
                            }
                            filas.add(AsistenteApoyo.mapa(
                                    "tipo", tipo == TipoIncidente.BOLETA ? "Boleta" : "Llamada de atención",
                                    "numero", fila.getNumero(),
                                    "fecha", fila.getFecha(),
                                    "estudiante", fila.getEstudiante() == null ? "" : fila.getEstudiante().getNombre(),
                                    "seccion", fila.getSeccion(),
                                    "motivo", fila.getMotivo(),
                                    "puntos", fila.getPuntos(),
                                    "docente", fila.getDocenteNombre(),
                                    "estado", fila.getEstadoLabel()));
                        }
                    }
                    return AsistenteApoyo.mapa("total", filas.size(), "incidentes", filas);
                });
    }

    private HerramientaAsistente envioDeNotasPendientes() {
        return AsistenteApoyo.lectura("envio_de_notas_pendientes",
                "Docentes con envío de notas pendiente en el período (cuántas combinaciones de materia y sección les faltan). "
                        + "Solo administración y dirección.",
                Map.of("periodo_id", AsistenteApoyo.prop("integer", "Id del período. Sin indicarlo, el vigente.")),
                List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    Long periodoId = resolverPeriodoId(ctx, entrada.get("periodo_id"));
                    List<Map<String, Object>> pendientes = envioNotasDocenteService
                            .listarPendientes(ctx.direccionId(), periodoId).stream()
                            .limit(MAX_FILAS)
                            .map(p -> AsistenteApoyo.mapa(
                                    "docente", p.nombre(),
                                    "pendientes", p.combosPendientes()))
                            .toList();
                    return AsistenteApoyo.mapa("periodo_id", periodoId, "docentes_pendientes", pendientes);
                });
    }

    private HerramientaAsistente matriculas() {
        return AsistenteApoyo.lectura("matriculas",
                "Prematrículas, renovaciones y matrículas abiertas en la dirección: estudiante, estado, año, "
                        + "sección, materias especiales y datos faltantes. Solo administración y dirección.",
                Map.of(
                        "tipo", AsistenteApoyo.prop("string", "Filtro opcional: todos, prematricula, borrador, renovacion o nuevo."),
                        "filtro", AsistenteApoyo.prop("string", "Parte del nombre o cédula del estudiante.")),
                List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    String tipo = AsistenteApoyo.texto(entrada.get("tipo"));
                    String filtro = AsistenteApoyo.texto(entrada.get("filtro"));
                    List<MatriculaEstudiante> lista = matriculaEstudianteService.listarUnificado(
                            ctx.direccionId(), tipo, filtro, null, null);
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (MatriculaEstudiante m : lista) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        List<String> faltantes = matriculaEstudianteService.calcularDatosFaltantes(ctx.direccionId(), m);
                        List<String> especiales = m.getMateriasEspeciales() == null ? List.of()
                                : m.getMateriasEspeciales().stream()
                                        .filter(mat -> mat != null && mat.getNombre() != null)
                                        .map(Materia::getNombre)
                                        .sorted(String.CASE_INSENSITIVE_ORDER)
                                        .toList();
                        filas.add(AsistenteApoyo.mapa(
                                "nombre", m.getNombre(),
                                "estado", m.getEstado() == null ? "" : m.getEstado().name(),
                                "borrador", Boolean.TRUE.equals(m.getBorradorPrematricula()),
                                "anio", m.getAnioMatricula(),
                                "seccion", m.getNivelAcademico() == null ? "Sin asignar" : AsistenteApoyo.seccionDe(m.getNivelAcademico()),
                                "materias_especiales", especiales,
                                "datos_faltantes", faltantes));
                    }
                    return AsistenteApoyo.mapa("total", lista.size(), "matriculas", filas);
                });
    }

    private HerramientaAsistente asistenciaDelPersonal() {
        return AsistenteApoyo.lectura("asistencia_del_personal",
                "Registros de entrada y salida del personal hoy en la dirección y conteo de presentes. "
                        + "Solo administración y dirección.",
                Map.of(), List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    Map<String, Long> conteo = registroAsistenciaService.obtenerConteoPersonalPresente(ctx.direccionId());
                    List<Map<String, Object>> registros = registroAsistenciaService
                            .obtenerRegistrosDelDia(ctx.direccionId()).stream()
                            .limit(MAX_FILAS)
                            .map(this::mapearRegistroPersonal)
                            .toList();
                    return AsistenteApoyo.mapa("resumen", conteo, "registros_hoy", registros);
                });
    }

    private Map<String, Object> mapearRegistroPersonal(RegistroAsistencia r) {
        return AsistenteApoyo.mapa(
                "persona", r.getUsuario() == null ? "" : r.getUsuario().getNombre(),
                "tipo", r.getTipo() == null ? "" : r.getTipo().name(),
                "hora", r.getFechaHora(),
                "observaciones", r.getObservaciones());
    }

    private HerramientaAsistente contactosExternos() {
        return AsistenteApoyo.lectura("contactos_externos",
                "Directorio de contactos externos de la dirección (instituciones, proveedores, MEP, etc.). "
                        + "Solo personal. El correo y teléfono se dicen solo si la pregunta los pide.",
                Map.of("filtro", AsistenteApoyo.prop("string", "Parte del nombre o tipo de contacto externo.")),
                List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = contactoExternoService
                            .listar(ctx.direccionId(), AsistenteApoyo.texto(entrada.get("filtro"))).stream()
                            .limit(MAX_FILAS)
                            .map(this::mapearContactoExterno)
                            .toList();
                    return AsistenteApoyo.mapa("contactos_externos", filas);
                });
    }

    private Map<String, Object> mapearContactoExterno(ContactoExterno c) {
        return AsistenteApoyo.mapa(
                "nombre", c.getNombre(),
                "tipo", c.getTipo(),
                "direccion", c.getDireccionFisica(),
                "telefono", c.getTelefono(),
                "email", c.getEmail(),
                "sitio_web", c.getSitioWeb());
    }

    private HerramientaAsistente bitacoraDireccion() {
        return AsistenteApoyo.lectura("bitacora_direccion",
                "Actividad y cambios recientes registrados en la bitácora de la dirección. Solo administración y dirección.",
                Map.of("modulo", AsistenteApoyo.prop("string",
                        "Módulo opcional, por ejemplo GESTION_ACADEMICA, PERSONAL, AGENDA, ESTUDIANTES o CONFIGURACION.")),
                List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    ModuloSistema modulo = resolverModulo(AsistenteApoyo.texto(entrada.get("modulo")));
                    List<Map<String, Object>> filas = bitacoraService.listar(ctx.direccionId(), modulo, null).stream()
                            .limit(30)
                            .map(this::mapearBitacora)
                            .toList();
                    return AsistenteApoyo.mapa("eventos", filas);
                });
    }

    private Map<String, Object> mapearBitacora(FilaBitacora f) {
        return AsistenteApoyo.mapa(
                "fecha", f.getFecha(),
                "modulo", f.getModulo() == null ? "" : f.getModulo().name(),
                "area", f.getArea(),
                "accion", f.getAccion() == null ? "" : f.getAccion().name(),
                "item", f.getItemTitulo(),
                "usuario", f.getUsuarioNombre(),
                "detalle", f.getDetalle());
    }

    private HerramientaAsistente misNotificaciones() {
        return AsistenteApoyo.lectura("mis_notificaciones",
                "Notificaciones no leídas del usuario autenticado.",
                Map.of(), List.of(),
                ctx -> ctx.usuarioId() != null,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = notificacionService.listarNoLeidas(ctx.usuarioId()).stream()
                            .limit(30)
                            .map(this::mapearNotificacion)
                            .toList();
                    return AsistenteApoyo.mapa("total_no_leidas", filas.size(), "notificaciones", filas);
                });
    }

    private Map<String, Object> mapearNotificacion(Notificacion n) {
        return AsistenteApoyo.mapa(
                "fecha", n.getFecha(),
                "mensaje", n.getMensaje());
    }

    private HerramientaAsistente institucionesYDirecciones() {
        return AsistenteApoyo.lectura("instituciones_y_direcciones",
                "Instituciones educativas y sus sedes/direcciones configuradas en la plataforma. Solo System Config.",
                Map.of(), List.of(),
                ctx -> ctx.roles().contains("ROLE_SYSTEM_CONFIG"),
                (entrada, ctx) -> {
                    if (!ctx.roles().contains("ROLE_SYSTEM_CONFIG")) {
                        throw new ErrorHerramienta("La herramienta instituciones_y_direcciones no está disponible.");
                    }
                    List<Map<String, Object>> instituciones = institucionService.listar().stream()
                            .limit(MAX_FILAS)
                            .map(this::mapearInstitucion)
                            .toList();
                    List<Map<String, Object>> direcciones = direccionService.listarActivasConInstitucion().stream()
                            .limit(MAX_FILAS)
                            .map(this::mapearDireccion)
                            .toList();
                    return AsistenteApoyo.mapa("instituciones", instituciones, "direcciones_activas", direcciones);
                });
    }

    private Map<String, Object> mapearInstitucion(Institucion i) {
        return AsistenteApoyo.mapa(
                "nombre", i.getNombre(),
                "activa", Boolean.TRUE.equals(i.getActiva()),
                "ubicacion", i.getUbicacionResumen());
    }

    private Map<String, Object> mapearDireccion(Direccion d) {
        return AsistenteApoyo.mapa(
                "nombre", d.getNombre(),
                "codigo", d.getCodigo(),
                "institucion", d.getInstitucion() == null ? "" : d.getInstitucion().getNombre(),
                "oferta", d.getOferta() == null ? "" : d.getOferta().name(),
                "principal", d.isPrincipal());
    }

    private HerramientaAsistente accesosRecientes() {
        return AsistenteApoyo.lectura("accesos_recientes",
                "Últimos registros de inicio y cierre de sesión en la plataforma (módulo Seguridad). Solo System Config.",
                Map.of(), List.of(),
                ctx -> ctx.roles().contains("ROLE_SYSTEM_CONFIG"),
                (entrada, ctx) -> {
                    if (!ctx.roles().contains("ROLE_SYSTEM_CONFIG")) {
                        throw new ErrorHerramienta("La herramienta accesos_recientes no está disponible.");
                    }
                    List<Map<String, Object>> filas = registroAccesoService.listarRecientes().stream()
                            .limit(30)
                            .map(this::mapearAcceso)
                            .toList();
                    return AsistenteApoyo.mapa("accesos", filas);
                });
    }

    private Map<String, Object> mapearAcceso(RegistroAcceso r) {
        return AsistenteApoyo.mapa(
                "fecha", r.getFecha(),
                "usuario", r.getUsuarioIdentificador(),
                "accion", r.getAccion() == null ? "" : r.getAccion().name(),
                "resultado", r.getResultado() == null ? "" : r.getResultado().name());
    }

    private Long resolverPeriodoId(ContextoAsistente ctx, Object pedido) {
        Long id = AsistenteApoyo.numero(pedido);
        if (id != null) {
            return id;
        }
        return configuracionAcademicaService.listarPeriodosActivos(ctx.direccionId()).stream()
                .max(Comparator.comparing(PeriodoAcademico::getFechaInicio))
                .map(PeriodoAcademico::getId)
                .orElseThrow(() -> new ErrorHerramienta("No hay un período activo."));
    }

    private static ModuloSistema resolverModulo(String nombre) {
        if (nombre == null) {
            return null;
        }
        String norm = AsistenteApoyo.normalizar(nombre).replaceAll("[\\s-]+", "_").toUpperCase(Locale.ROOT);
        for (ModuloSistema modulo : ModuloSistema.values()) {
            if (modulo.name().equals(norm) || modulo.name().contains(norm)) {
                return modulo;
            }
        }
        return null;
    }
}
