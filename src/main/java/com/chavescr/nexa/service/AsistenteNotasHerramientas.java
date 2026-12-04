package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.NotasAusenciaDetalle;
import com.chavescr.nexa.dto.NotasBoletaDetalle;
import com.chavescr.nexa.dto.NotasConductaDetalle;
import com.chavescr.nexa.dto.NotasDesgloseFila;
import com.chavescr.nexa.dto.NotasLlamadaDetalle;
import com.chavescr.nexa.dto.NotasMateriaDetalle;
import com.chavescr.nexa.dto.NotasRubroDetalle;
import com.chavescr.nexa.entity.PeriodoAcademico;

/**
 * Desglose de Notas. Gestión ve toda la dirección; el docente, las secciones donde es guía.
 * Padre y estudiante no entran: su nota del período sale del resumen del inicio.
 */
@Service
public class AsistenteNotasHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_RUBROS = 30;

    private final NotasConsultaService notasConsultaService;
    private final ConfiguracionAcademicaService configuracionAcademicaService;

    public AsistenteNotasHerramientas(NotasConsultaService notasConsultaService,
            ConfiguracionAcademicaService configuracionAcademicaService) {
        this.notasConsultaService = notasConsultaService;
        this.configuracionAcademicaService = configuracionAcademicaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(desglose(), detalle(), ausencias(), llamadas(), boletas(), conducta());
    }

    private HerramientaAsistente desglose() {
        return lectura("desglose_de_notas",
                "Nota de cada componente de un estudiante en el período: cotidiano, tareas, proyecto, pruebas, "
                        + "asistencia y promedio. Solo Notas.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                (entrada, ctx) -> {
                    Long estudianteId = exigirId(entrada.get("estudiante_id"), "estudiante_id");
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (NotasDesgloseFila fila : notasConsultaService.desglose(ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), estudianteId, periodo(ctx, entrada.get("periodo_id")))) {
                        filas.add(AsistenteApoyo.mapa("materia_id", fila.getMateriaId(), "materia", fila.getNombre(),
                                "docente", fila.getDocente(), "cotidiano", fila.getCotidiano(), "tareas",
                                fila.getTareas(), "proyecto", fila.getProyecto(), "pruebas", fila.getPruebas(),
                                "asistencia", fila.getAsistencia(), "promedio", fila.getPromedio()));
                    }
                    return AsistenteApoyo.mapa("materias", filas);
                });
    }

    private HerramientaAsistente detalle() {
        return lectura("detalle_de_materia",
                "Rubros que forman la nota de una materia: título, fecha, nota y estado. El componente es "
                        + "COTIDIANO, TAREA, PROYECTO, EXAMEN o ASISTENCIA.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "materia_id", AsistenteApoyo.prop("integer", "Id de la materia, sale del desglose."),
                        "componente", AsistenteApoyo.prop("string", "COTIDIANO, TAREA, PROYECTO, EXAMEN o ASISTENCIA."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id", "materia_id", "componente"),
                (entrada, ctx) -> {
                    NotasMateriaDetalle detalle = notasConsultaService.detalleMateria(ctx.direccionId(),
                            ctx.usuarioId(), ctx.esGestionEscolar(),
                            exigirId(entrada.get("estudiante_id"), "estudiante_id"),
                            periodo(ctx, entrada.get("periodo_id")),
                            exigirId(entrada.get("materia_id"), "materia_id"),
                            normalizarComponente(AsistenteApoyo.texto(entrada.get("componente"))));
                    List<Map<String, Object>> rubros = new ArrayList<>();
                    for (NotasRubroDetalle rubro : detalle.getRubros()) {
                        if (rubros.size() >= MAX_RUBROS) {
                            break;
                        }
                        rubros.add(AsistenteApoyo.mapa("titulo", rubro.getTitulo(), "fecha", rubro.getFecha(),
                                "nota", rubro.getNota(), "estado", rubro.getEstado()));
                    }
                    return AsistenteApoyo.mapa("materia", detalle.getMateria(), "componente", detalle.getComponente(),
                            "promedio", detalle.getPromedioTexto(), "leyenda", detalle.getLeyenda(), "rubros", rubros);
                });
    }

    private HerramientaAsistente ausencias() {
        return lectura("ausencias_del_periodo",
                "Ausencias y tardías de un estudiante en el período, lección por lección.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                (entrada, ctx) -> {
                    var periodo = notasConsultaService.ausencias(ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), exigirId(entrada.get("estudiante_id"), "estudiante_id"),
                            periodo(ctx, entrada.get("periodo_id")));
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (NotasAusenciaDetalle registro : periodo.getRegistros()) {
                        if (filas.size() >= MAX_RUBROS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("fecha", registro.getFecha(), "materia", registro.getMateria(),
                                "leccion", registro.getLeccion(), "tipo", registro.getTipo(), "profesor",
                                registro.getProfesor()));
                    }
                    return AsistenteApoyo.mapa("justificadas", periodo.getJustificadas(), "injustificadas",
                            periodo.getInjustificadas(), "tardias_justificadas", periodo.getTardiasJustificadas(),
                            "tardias_injustificadas", periodo.getTardiasInjustificadas(), "registros", filas);
                });
    }

    private HerramientaAsistente llamadas() {
        return lectura("llamadas_de_atencion",
                "Llamadas de atención de un estudiante en el período: fecha, motivo, estado y docente.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                (entrada, ctx) -> {
                    var periodo = notasConsultaService.llamadas(ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), exigirId(entrada.get("estudiante_id"), "estudiante_id"),
                            periodo(ctx, entrada.get("periodo_id")));
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (NotasLlamadaDetalle registro : periodo.getRegistros()) {
                        filas.add(AsistenteApoyo.mapa("fecha", registro.getFecha(), "motivo", registro.getMotivo(),
                                "descripcion", registro.getDescripcion(), "docente", registro.getDocente(), "estado",
                                registro.getEstado()));
                    }
                    return AsistenteApoyo.mapa("llamadas", filas);
                });
    }

    private HerramientaAsistente boletas() {
        return lectura("boletas_del_estudiante",
                "Boletas de un estudiante en el período: fecha, motivo, puntos, estado y docente.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                (entrada, ctx) -> {
                    var periodo = notasConsultaService.boletas(ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), exigirId(entrada.get("estudiante_id"), "estudiante_id"),
                            periodo(ctx, entrada.get("periodo_id")));
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (NotasBoletaDetalle registro : periodo.getRegistros()) {
                        filas.add(AsistenteApoyo.mapa("fecha", registro.getFecha(), "motivo", registro.getMotivo(),
                                "puntos", registro.getPuntos(), "descripcion", registro.getDescripcion(), "docente",
                                registro.getDocente(), "estado", registro.getEstado()));
                    }
                    return AsistenteApoyo.mapa("boletas", filas);
                });
    }

    private HerramientaAsistente conducta() {
        return lectura("detalle_de_conducta",
                "Cuenta que explica la nota de conducta del período: base, rebajas y nota.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                (entrada, ctx) -> {
                    NotasConductaDetalle detalle = notasConsultaService.detalleConducta(ctx.direccionId(),
                            ctx.usuarioId(), ctx.esGestionEscolar(),
                            exigirId(entrada.get("estudiante_id"), "estudiante_id"),
                            periodo(ctx, entrada.get("periodo_id")), null);
                    List<Map<String, Object>> cuentas = new ArrayList<>();
                    for (NotasConductaDetalle.Cuenta cuenta : detalle.getCuentas()) {
                        List<Map<String, Object>> lineas = new ArrayList<>();
                        for (NotasConductaDetalle.Linea linea : cuenta.getLineas()) {
                            lineas.add(AsistenteApoyo.mapa("concepto", linea.getConcepto(), "cantidad",
                                    linea.getCantidad(), "puntos", linea.getPuntos()));
                        }
                        cuentas.add(AsistenteApoyo.mapa("periodo", cuenta.getPeriodo(), "nota", cuenta.getNota(),
                                "lineas", lineas));
                    }
                    return AsistenteApoyo.mapa("nota", detalle.getNota(), "cuentas", cuentas);
                });
    }

    private HerramientaAsistente lectura(String nombre, String descripcion, Map<String, Object> propiedades,
            List<String> requeridos,
            java.util.function.BiFunction<Map<String, Object>, ContextoAsistente, Object> ejecutar) {
        return AsistenteApoyo.lectura(nombre, descripcion, propiedades, requeridos, ContextoAsistente::esStaffEscolar,
                ejecutar);
    }

    private static String normalizarComponente(String componente) {
        if (componente == null) {
            return null;
        }
        String norm = AsistenteApoyo.normalizar(componente);
        return switch (norm) {
            case "cotidiano", "cotidianos", "trabajo cotidiano" -> "COTIDIANO";
            case "tarea", "tareas" -> "TAREA";
            case "proyecto", "proyectos" -> "PROYECTO";
            case "examen", "examenes", "prueba", "pruebas" -> "EXAMEN";
            case "asistencia", "asistencias" -> "ASISTENCIA";
            default -> componente.toUpperCase(java.util.Locale.ROOT);
        };
    }

    private Long exigirId(Object valor, String campo) {
        Long id = AsistenteApoyo.numero(valor);
        if (id == null) {
            throw new ErrorHerramienta("Falta " + campo + ".");
        }
        return id;
    }

    private Long periodo(ContextoAsistente ctx, Object pedido) {
        Long id = AsistenteApoyo.numero(pedido);
        if (id != null) {
            return id;
        }
        return configuracionAcademicaService.listarPeriodosActivos(ctx.direccionId()).stream()
                .max(Comparator.comparing(PeriodoAcademico::getFechaInicio))
                .map(PeriodoAcademico::getId)
                .orElseThrow(() -> new ErrorHerramienta("No hay un período activo."));
    }
}
