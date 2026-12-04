package com.chavescr.nexa.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.DetalleAsistencia;
import com.chavescr.nexa.dto.FilaAsistencia;
import com.chavescr.nexa.dto.FilaPromedio;
import com.chavescr.nexa.dto.VistaSubgrupos;
import com.chavescr.nexa.entity.HistorialCambio;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.TipoComponente;

/** Lecturas de Gestión académica. El docente ve las materias y secciones que imparte, no solo las que guía. */
@Service
public class AsistenteGestionHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_FILAS = 40;

    private final GestionAcademicaService gestionAcademicaService;
    private final PromedioService promedioService;
    private final TipoComponenteService tipoComponenteService;
    private final HistorialCambioService historialCambioService;
    private final SubgrupoService subgrupoService;
    private final AsistenciaService asistenciaService;
    private final AlcanceDocenteService alcanceDocenteService;
    private final ConfiguracionAcademicaService configuracionAcademicaService;

    public AsistenteGestionHerramientas(GestionAcademicaService gestionAcademicaService,
            PromedioService promedioService, TipoComponenteService tipoComponenteService,
            HistorialCambioService historialCambioService, SubgrupoService subgrupoService,
            AsistenciaService asistenciaService, AlcanceDocenteService alcanceDocenteService,
            ConfiguracionAcademicaService configuracionAcademicaService) {
        this.gestionAcademicaService = gestionAcademicaService;
        this.promedioService = promedioService;
        this.tipoComponenteService = tipoComponenteService;
        this.historialCambioService = historialCambioService;
        this.subgrupoService = subgrupoService;
        this.asistenciaService = asistenciaService;
        this.alcanceDocenteService = alcanceDocenteService;
        this.configuracionAcademicaService = configuracionAcademicaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(carga(), promedio(), historial(), subgrupos(), asistencia());
    }

    private HerramientaAsistente carga() {
        return staff("carga_academica",
                "Materias (incluyendo cuáles son materias especiales) y secciones que esta persona puede ver en Gestión académica.",
                Map.of(), List.of(),
                (entrada, ctx) -> {
                    Long docenteId = AsistenteApoyo.docenteSiNoEsDireccion(ctx);
                    List<Materia> listaMaterias = gestionAcademicaService.materias(ctx.direccionId(), docenteId);
                    List<String> materias = listaMaterias.stream()
                            .map(Materia::getNombre).toList();
                    List<String> materiasEspeciales = listaMaterias.stream()
                            .filter(m -> Boolean.TRUE.equals(m.getEspecial()))
                            .map(Materia::getNombre).toList();
                    List<String> secciones = gestionAcademicaService.secciones(ctx.direccionId(), docenteId).stream()
                            .map(AsistenteApoyo::seccionDe).toList();
                    return AsistenteApoyo.mapa("materias", materias, "materias_especiales", materiasEspeciales,
                            "secciones", secciones);
                });
    }

    private HerramientaAsistente promedio() {
        return staff("promedio_de_materia",
                "Promedio del período de una materia y sección: nombre del estudiante, notas por rubro y promedio. "
                        + "Solo las materias y secciones que Gestión académica le muestra.",
                Map.of(
                        "seccion", AsistenteApoyo.prop("string", "Grado y sección, por ejemplo 8-2."),
                        "materia", AsistenteApoyo.prop("string", "Nombre de la materia.")),
                List.of("seccion", "materia"),
                (entrada, ctx) -> {
                    NivelAcademico nivel = seccion(ctx, AsistenteApoyo.texto(entrada.get("seccion")));
                    Materia materia = materia(ctx, AsistenteApoyo.texto(entrada.get("materia")));
                    List<TipoComponente> tipos = tipoComponenteService.listarActivosSinAsegurar(ctx.direccionId());
                    List<String> columnas = tipos.stream().map(TipoComponente::getNombre).toList();
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (FilaPromedio fila : promedioService.calcularPromedio(ctx.direccionId(), nivel.getId(),
                            materia.getId(), tipos)) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("estudiante",
                                fila.getEstudiante() == null ? "" : fila.getEstudiante().getNombre(),
                                "notas", fila.getNotas(), "asistencia", fila.getAsistencia(), "promedio",
                                fila.getPromedioFinal()));
                    }
                    return AsistenteApoyo.mapa("columnas", columnas, "filas", filas);
                });
    }

    private HerramientaAsistente historial() {
        return staff("historial_de_cambios",
                "Cambios registrados en una materia y sección: fecha, qué cambió, quién y el detalle.",
                Map.of(
                        "seccion", AsistenteApoyo.prop("string", "Grado y sección, por ejemplo 8-2."),
                        "materia", AsistenteApoyo.prop("string", "Nombre de la materia.")),
                List.of("seccion", "materia"),
                (entrada, ctx) -> {
                    NivelAcademico nivel = seccion(ctx, AsistenteApoyo.texto(entrada.get("seccion")));
                    Materia materia = materia(ctx, AsistenteApoyo.texto(entrada.get("materia")));
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (HistorialCambio cambio : historialCambioService.listar(ctx.direccionId(), nivel.getId(),
                            materia.getId())) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("fecha", cambio.getFecha(), "item", cambio.getItemTitulo(),
                                "usuario", cambio.getUsuarioNombre(), "detalle", cambio.getDetalle()));
                    }
                    return AsistenteApoyo.mapa("cambios", filas);
                });
    }

    private HerramientaAsistente subgrupos() {
        return staff("subgrupos",
                "Subgrupos de una sección: cada franja, las opciones y los estudiantes asignados o pendientes.",
                Map.of("seccion", AsistenteApoyo.prop("string", "Grado y sección, por ejemplo 8-2.")),
                List.of("seccion"),
                (entrada, ctx) -> {
                    NivelAcademico nivel = seccion(ctx, AsistenteApoyo.texto(entrada.get("seccion")));
                    Long periodoId = periodo(ctx);
                    VistaSubgrupos vista = subgrupoService.consultar(ctx.direccionId(), periodoId, nivel.getId(), null);
                    List<Map<String, Object>> franjas = new ArrayList<>();
                    for (VistaSubgrupos.Franja franja : vista.franjas()) {
                        List<Map<String, Object>> opciones = new ArrayList<>();
                        for (VistaSubgrupos.Opcion opcion : franja.opciones()) {
                            opciones.add(AsistenteApoyo.mapa("nombre", opcion.nombre(), "estudiantes",
                                    opcion.alumnos().stream().map(AsistenteGestionHerramientas::mapearAlumnoSubgrupo).toList()));
                        }
                        franjas.add(AsistenteApoyo.mapa("titulo", franja.titulo(), "opciones", opciones, "pendientes",
                                franja.pendientes().stream().map(AsistenteGestionHerramientas::mapearAlumnoSubgrupo).toList()));
                    }
                    return AsistenteApoyo.mapa("seccion", vista.nivelNombre(), "franjas", franjas);
                });
    }

    private static Object mapearAlumnoSubgrupo(VistaSubgrupos.Alumno alumno) {
        if (alumno.materiasEspeciales() == null || alumno.materiasEspeciales().isEmpty()) {
            return alumno.nombre();
        }
        return AsistenteApoyo.mapa(
                "nombre", alumno.nombre(),
                "materias_especiales", alumno.materiasEspeciales().stream()
                        .map(VistaSubgrupos.MateriaEspecial::nombre)
                        .toList());
    }

    private HerramientaAsistente asistencia() {
        return staff("asistencia_de_estudiante",
                "Tardías y ausencias de un estudiante en el año, como el detalle de Gestión académica. "
                        + "Si además indicas sección, materia, lección y fecha, devuelve la lista de esa lección.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante, para el detalle del año."),
                        "seccion", AsistenteApoyo.prop("string", "Sección de la lista, por ejemplo 8-2."),
                        "materia", AsistenteApoyo.prop("string", "Materia de la lista."),
                        "leccion", AsistenteApoyo.prop("integer", "Número de lección."),
                        "fecha", AsistenteApoyo.prop("string", "Fecha AAAA-MM-DD. Sin indicarla, hoy.")),
                List.of(),
                (entrada, ctx) -> {
                    String seccion = AsistenteApoyo.texto(entrada.get("seccion"));
                    String materia = AsistenteApoyo.texto(entrada.get("materia"));
                    if (seccion != null && materia != null) {
                        return lista(ctx, seccion, materia, AsistenteApoyo.entero(entrada.get("leccion")),
                                AsistenteApoyo.fecha(entrada.get("fecha")));
                    }
                    Long estudianteId = AsistenteApoyo.numero(entrada.get("estudiante_id"));
                    if (estudianteId == null) {
                        throw new ErrorHerramienta("Indica el estudiante_id, o la sección y la materia de la lista.");
                    }
                    DetalleAsistencia detalle = asistenciaService.detalleEstudiante(ctx.direccionId(), estudianteId,
                            AsistenteApoyo.docenteSiNoEsDireccion(ctx));
                    List<Map<String, Object>> periodos = new ArrayList<>();
                    for (DetalleAsistencia.Periodo periodo : detalle.getPeriodos()) {
                        List<Map<String, Object>> cuadros = periodo.getCuadros().stream()
                                .map(cuadro -> AsistenteApoyo.mapa("etiqueta", cuadro.getEtiqueta(), "cantidad",
                                        cuadro.getCantidad(), "puntos", cuadro.getPuntos()))
                                .toList();
                        List<Map<String, Object>> filas = new ArrayList<>();
                        for (DetalleAsistencia.Fila fila : periodo.getFilas()) {
                            if (filas.size() >= MAX_FILAS) {
                                break;
                            }
                            filas.add(AsistenteApoyo.mapa("fecha", fila.getFecha(), "materia", fila.getMateria(),
                                    "leccion", fila.getLeccion(), "estado", fila.getEstado(), "docente",
                                    fila.getDocente()));
                        }
                        periodos.add(AsistenteApoyo.mapa("codigo", periodo.getCodigo(), "rango", periodo.getRango(),
                                "cuadros", cuadros, "filas", filas));
                    }
                    return AsistenteApoyo.mapa("nombre", detalle.getNombre(), "periodos", periodos);
                });
    }

    private Map<String, Object> lista(ContextoAsistente ctx, String seccion, String materiaNombre, Integer leccion,
            LocalDate fecha) {
        NivelAcademico nivel = seccion(ctx, seccion);
        Materia materia = materia(ctx, materiaNombre);
        LocalDate dia = fecha != null ? fecha : LocalDate.now(DashboardService.ZONA);
        Long docenteId = AsistenteApoyo.docenteSiNoEsDireccion(ctx);
        List<Integer> lecciones = alcanceDocenteService.leccionesVisiblesEnPeriodo(ctx.direccionId(), periodo(ctx),
                nivel.getId(), materia.getId(), diaDe(dia), docenteId);
        if (leccion == null) {
            return AsistenteApoyo.mapa("lecciones", lecciones);
        }
        if (!lecciones.contains(leccion)) {
            throw new ErrorHerramienta("Esa lección no está en el horario que puedes consultar.");
        }
        List<Map<String, Object>> filas = new ArrayList<>();
        for (FilaAsistencia fila : asistenciaService.listarFilas(ctx.direccionId(), nivel.getId(), dia,
                materia.getId(), leccion)) {
            filas.add(AsistenteApoyo.mapa("estudiante",
                    fila.getEstudiante() == null ? "" : fila.getEstudiante().getNombre(),
                    "estado", fila.getEstado() == null ? "sin registrar" : fila.getEstado().name(),
                    "observaciones", fila.getObservaciones()));
        }
        return AsistenteApoyo.mapa("fecha", dia, "lista", filas);
    }

    private HerramientaAsistente staff(String nombre, String descripcion, Map<String, Object> propiedades,
            List<String> requeridos,
            java.util.function.BiFunction<Map<String, Object>, ContextoAsistente, Object> ejecutar) {
        return AsistenteApoyo.lectura(nombre, descripcion, propiedades, requeridos, ContextoAsistente::esStaffEscolar,
                ejecutar);
    }

    private NivelAcademico seccion(ContextoAsistente ctx, String nombre) {
        if (nombre == null) {
            throw new ErrorHerramienta("Falta la sección.");
        }
        return AsistenteApoyo.nivelPorSeccion(
                gestionAcademicaService.secciones(ctx.direccionId(), AsistenteApoyo.docenteSiNoEsDireccion(ctx)),
                nombre);
    }

    private Materia materia(ContextoAsistente ctx, String nombre) {
        if (nombre == null) {
            throw new ErrorHerramienta("Falta la materia.");
        }
        return AsistenteApoyo.materiaPorNombre(
                gestionAcademicaService.materias(ctx.direccionId(), AsistenteApoyo.docenteSiNoEsDireccion(ctx)),
                nombre);
    }

    private Long periodo(ContextoAsistente ctx) {
        return configuracionAcademicaService.listarPeriodosActivos(ctx.direccionId()).stream()
                .max(Comparator.comparing(PeriodoAcademico::getFechaInicio))
                .map(PeriodoAcademico::getId)
                .orElseThrow(() -> new ErrorHerramienta("No hay un período activo."));
    }

    private static String diaDe(LocalDate fecha) {
        DayOfWeek dia = fecha.getDayOfWeek();
        return switch (dia) {
            case MONDAY -> "LUNES";
            case TUESDAY -> "MARTES";
            case WEDNESDAY -> "MIERCOLES";
            case THURSDAY -> "JUEVES";
            case FRIDAY -> "VIERNES";
            case SATURDAY -> "SABADO";
            default -> "DOMINGO";
        };
    }
}
