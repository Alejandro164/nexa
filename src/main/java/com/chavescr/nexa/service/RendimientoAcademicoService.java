package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.NotasBoletaDetalle;
import com.chavescr.nexa.dto.NotasConductaDetalle;
import com.chavescr.nexa.dto.NotasConductaDetalle.Cuenta;
import com.chavescr.nexa.dto.NotasDesgloseFila;
import com.chavescr.nexa.dto.NotasLlamadaDetalle;
import com.chavescr.nexa.dto.NotasMateriaDetalle;
import com.chavescr.nexa.dto.VistaEscala;
import com.chavescr.nexa.dto.VistaRendimiento;
import com.chavescr.nexa.dto.VistaRendimiento.Apelaciones;
import com.chavescr.nexa.dto.VistaRendimiento.Asistencia;
import com.chavescr.nexa.dto.VistaRendimiento.Boletas;
import com.chavescr.nexa.dto.VistaRendimiento.ComponentePromedio;
import com.chavescr.nexa.dto.VistaRendimiento.Conducta;
import com.chavescr.nexa.dto.VistaRendimiento.EstudianteHeader;
import com.chavescr.nexa.dto.VistaRendimiento.FilaApelacion;
import com.chavescr.nexa.dto.VistaRendimiento.FilaAsistencia;
import com.chavescr.nexa.dto.VistaRendimiento.Llamadas;
import com.chavescr.nexa.dto.VistaRendimiento.MateriaPromedio;
import com.chavescr.nexa.dto.VistaRendimiento.MenuEstudiante;
import com.chavescr.nexa.dto.VistaRendimiento.Notas;
import com.chavescr.nexa.dto.VistaRendimiento.OpcionEstudiante;
import com.chavescr.nexa.dto.VistaRendimiento.PeriodoItem;
import com.chavescr.nexa.dto.VistaRendimiento.ResumenPromedioGeneral;
import com.chavescr.nexa.dto.VistaRendimiento.ResumenPromedioMateria;
import com.chavescr.nexa.entity.AsistenciaEstudiante.EstadoAsistencia;
import com.chavescr.nexa.entity.CicloEducativo;
import com.chavescr.nexa.entity.IncidenteConducta;
import com.chavescr.nexa.entity.IncidenteConducta.EstadoIncidente;
import com.chavescr.nexa.entity.IncidenteConducta.TipoIncidente;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.AsistenciaEstudianteRepository;
import com.chavescr.nexa.repository.IncidenteConductaRepository;
import com.chavescr.nexa.repository.PeriodoAcademicoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

/**
 * Resuelve la vista de Rendimiento Académico para un estudiante concreto dentro de la dirección activa,
 * garantizando aislamiento por rol (estudiante solo se ve a sí mismo, padre solo a sus hijos activos en la
 * dirección, admin a los estudiantes activos de la dirección).
 */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class RendimientoAcademicoService {

    public static final String SESSION_ESTUDIANTE_ID = "SESSION_ESTUDIANTE_RENDIMIENTO_ID";

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final UsuarioRepository usuarioRepository;
    private final PeriodoAcademicoRepository periodoRepository;
    private final AsistenciaEstudianteRepository asistenciaRepository;
    private final IncidenteConductaRepository incidenteRepository;
    private final NotasConsultaService notasConsultaService;
    private final EscalaNotasService escalaNotasService;
    private final RebajaConductaService rebajaConductaService;

    public RendimientoAcademicoService(UsuarioRepository usuarioRepository,
            PeriodoAcademicoRepository periodoRepository,
            AsistenciaEstudianteRepository asistenciaRepository,
            IncidenteConductaRepository incidenteRepository,
            NotasConsultaService notasConsultaService,
            EscalaNotasService escalaNotasService,
            RebajaConductaService rebajaConductaService) {
        this.usuarioRepository = usuarioRepository;
        this.periodoRepository = periodoRepository;
        this.asistenciaRepository = asistenciaRepository;
        this.incidenteRepository = incidenteRepository;
        this.notasConsultaService = notasConsultaService;
        this.escalaNotasService = escalaNotasService;
        this.rebajaConductaService = rebajaConductaService;
    }

    /**
     * Construye el selector de estudiante para el sidebar.
     * Solo es visible cuando el usuario puede ver más de un estudiante (padre con 2+ hijos o admin con 2+ estudiantes).
     */
    public MenuEstudiante menuEstudiante(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId) {
        if (direccionId == null || usuarioId == null || roles == null) {
            return new MenuEstudiante(false, null, List.of());
        }
        boolean esAdmin = roles.contains("ROLE_ADMIN");
        boolean esPadre = roles.contains("ROLE_PADRE");
        if (!esAdmin && !esPadre) {
            return new MenuEstudiante(false, null, List.of());
        }
        List<Usuario> candidatos = estudiantesPermitidos(direccionId, usuarioId, roles);
        if (candidatos.size() <= 1) {
            return new MenuEstudiante(false, null, List.of());
        }
        Usuario actual = elegirEstudiante(candidatos, estudianteSeleccionadoId);
        List<OpcionEstudiante> opciones = candidatos.stream()
                .map(u -> new OpcionEstudiante(
                        u.getId(),
                        nombreDe(u),
                        iniciales(u.getNombre()),
                        seccionDe(u),
                        actual != null && actual.getId().equals(u.getId())))
                .toList();
        OpcionEstudiante actualOp = opciones.stream().filter(OpcionEstudiante::actual).findFirst().orElse(opciones.get(0));
        return new MenuEstudiante(true, actualOp, opciones);
    }

    /** Valida que el estudiante solicitado esté permitido para el usuario en la dirección activa. */
    public boolean puedeSeleccionarEstudiante(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteId) {
        if (direccionId == null || usuarioId == null || estudianteId == null || roles == null) {
            return false;
        }
        return estudiantesPermitidos(direccionId, usuarioId, roles).stream()
                .anyMatch(u -> estudianteId.equals(u.getId()));
    }

    public Conducta conducta(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            return new Conducta(ctx.header(), ctx.periodos(), ctx.periodoId(), "—", 0, 100, 0, "", "",
                    List.of(), List.of(), ctx.aviso());
        }
        if (ctx.estudiante().getNivelAcademico() == null) {
            return new Conducta(ctx.header(), ctx.periodos(), ctx.periodoId(), "—", 0, 100, 0, "", "",
                    List.of(), List.of(), "Este estudiante aún no tiene una sección asignada.");
        }
        NotasConductaDetalle detalle = notasConsultaService.detalleConducta(
                direccionId, usuarioId, true, ctx.estudiante().getId(), ctx.periodo().getId(), null);
        Cuenta cuenta = detalle.getCuentas().isEmpty() ? null : detalle.getCuentas().get(0);
        int nota = cuenta == null ? CalculoRebaja.NOTA_INICIAL : cuenta.getNota();
        int base = cuenta == null ? CalculoRebaja.NOTA_INICIAL : cuenta.getBase();
        int rebajas = Math.max(0, base - nota);
        VistaEscala escala = escalaDe(direccionId, ctx.estudiante());
        VistaEscala.Tramo tramo = escala.tramo(nota);
        return new Conducta(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                String.format(Locale.US, "%.2f", (double) nota),
                nota,
                base,
                rebajas,
                tramo.nombre(),
                tramo.tono(),
                cuenta == null ? List.of() : cuenta.getLineas(),
                cuenta == null ? List.of() : cuenta.getRegistros(),
                null);
    }

    public Notas notas(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        boolean conAsistencia = rebajaConductaService.asistenciaRebajaComponente(direccionId);
        if (ctx.aviso() != null) {
            return new Notas(ctx.header(), ctx.periodos(), ctx.periodoId(),
                    escalaNotasService.vista(direccionId, null), conAsistencia, "—", "", 0, 0, 0, List.of(),
                    ctx.aviso());
        }
        if (ctx.estudiante().getNivelAcademico() == null) {
            return new Notas(ctx.header(), ctx.periodos(), ctx.periodoId(),
                    escalaDe(direccionId, ctx.estudiante()), conAsistencia, "—", "", 0, 0, 0, List.of(),
                    "Este estudiante aún no tiene una sección asignada.");
        }
        CicloEducativo ciclo = ctx.estudiante().getNivelAcademico().getCicloEfectivo();
        VistaEscala escala = escalaNotasService.vista(direccionId, ciclo);
        int aprobacion = escalaNotasService.obtener(direccionId, ciclo).getNotaAprobacion();
        List<NotasDesgloseFila> filas = notasConsultaService.desglose(
                direccionId, usuarioId, true, ctx.estudiante().getId(), ctx.periodo().getId());

        double suma = 0;
        int conNota = 0;
        int aprobadas = 0;
        int enRiesgo = 0;
        for (NotasDesgloseFila fila : filas) {
            if (fila.getPromedio() != null) {
                double p = fila.getPromedio();
                suma += p;
                conNota++;
                if (p >= aprobacion) {
                    aprobadas++;
                } else {
                    enRiesgo++;
                }
            }
        }
        String promedioTexto = "—";
        String promedioTono = "";
        if (conNota > 0) {
            double promedio = Math.round((suma / conNota) * 100.0) / 100.0;
            promedioTexto = String.format(Locale.US, "%.2f", promedio);
            promedioTono = escala.tono(promedio);
        }
        return new Notas(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                escala,
                conAsistencia,
                promedioTexto,
                promedioTono,
                filas.size(),
                aprobadas,
                enRiesgo,
                filas,
                null);
    }

    public record DetalleRubrosResultado(VistaEscala escala, NotasMateriaDetalle detalle) {
    }

    public DetalleRubrosResultado detalleRubros(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId, Long materiaId, String clave) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            throw new IllegalArgumentException(ctx.aviso());
        }
        if (ctx.estudiante().getNivelAcademico() == null) {
            throw new IllegalArgumentException("Este estudiante aún no tiene una sección asignada.");
        }
        VistaEscala escala = escalaDe(direccionId, ctx.estudiante());
        NotasMateriaDetalle detalle = notasConsultaService.detalleMateria(
                direccionId, usuarioId, true, ctx.estudiante().getId(), ctx.periodo().getId(), materiaId, clave);
        return new DetalleRubrosResultado(escala, detalle);
    }

    public ResumenPromedioMateria detallePromedioMateria(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId, Long materiaId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            throw new IllegalArgumentException(ctx.aviso());
        }
        if (ctx.estudiante().getNivelAcademico() == null) {
            throw new IllegalArgumentException("Este estudiante aún no tiene una sección asignada.");
        }
        CicloEducativo ciclo = ctx.estudiante().getNivelAcademico().getCicloEfectivo();
        VistaEscala escala = escalaNotasService.vista(direccionId, ciclo);
        int aprobacion = escalaNotasService.obtener(direccionId, ciclo).getNotaAprobacion();
        NotasConsultaService.PromedioMateriaCalculo calculo = notasConsultaService.detallePromedioMateria(
                direccionId, usuarioId, true, ctx.estudiante().getId(), ctx.periodo().getId(), materiaId);

        Double promedio = calculo.promedio();
        String promedioTexto = promedio == null ? "—" : String.format(Locale.US, "%.2f", promedio);
        VistaEscala.Tramo tramo = promedio == null ? null : escala.tramo(promedio);
        boolean aprobada = promedio != null && promedio >= aprobacion;

        List<ComponentePromedio> componentes = calculo.componentes().stream()
                .map(c -> new ComponentePromedio(
                        c.nombre(),
                        c.pesoConfigurado(),
                        c.pesoEfectivoTexto(),
                        c.nota(),
                        c.nota() == null ? "—" : String.format(Locale.US, "%.2f", c.nota().doubleValue()),
                        c.aporte() == null ? "—" : String.format(Locale.US, "%.2f", c.aporte()),
                        c.entra(),
                        c.estadoTexto()))
                .toList();

        return new ResumenPromedioMateria(
                calculo.materia(),
                calculo.periodoCodigo(),
                escala,
                promedio,
                promedioTexto,
                tramo == null ? "" : tramo.nombre(),
                tramo == null ? "" : tramo.tono(),
                aprobada,
                calculo.evaluados(),
                calculo.totalComponentes(),
                calculo.pesoEvaluado(),
                calculo.pesoEvaluado() > 0 && calculo.pesoEvaluado() != 100,
                componentes,
                calculo.leyenda());
    }

    public ResumenPromedioGeneral detallePromedioGeneral(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            throw new IllegalArgumentException(ctx.aviso());
        }
        if (ctx.estudiante().getNivelAcademico() == null) {
            throw new IllegalArgumentException("Este estudiante aún no tiene una sección asignada.");
        }
        CicloEducativo ciclo = ctx.estudiante().getNivelAcademico().getCicloEfectivo();
        VistaEscala escala = escalaNotasService.vista(direccionId, ciclo);
        int aprobacion = escalaNotasService.obtener(direccionId, ciclo).getNotaAprobacion();
        List<NotasDesgloseFila> filas = notasConsultaService.desglose(
                direccionId, usuarioId, true, ctx.estudiante().getId(), ctx.periodo().getId());

        double suma = 0;
        int conNota = 0;
        int aprobadas = 0;
        int enRiesgo = 0;
        List<MateriaPromedio> materias = new ArrayList<>(filas.size());
        for (NotasDesgloseFila fila : filas) {
            Double p = fila.getPromedio();
            boolean entra = p != null;
            boolean aprobada = false;
            String tramoNombre = "";
            String tramoTono = "";
            if (entra) {
                suma += p;
                conNota++;
                aprobada = p >= aprobacion;
                if (aprobada) {
                    aprobadas++;
                } else {
                    enRiesgo++;
                }
                VistaEscala.Tramo tramo = escala.tramo(p);
                tramoNombre = tramo.nombre();
                tramoTono = tramo.tono();
            }
            materias.add(new MateriaPromedio(
                    fila.getNombre(),
                    fila.getDocente(),
                    p,
                    p == null ? "—" : fila.getPromedioTexto(),
                    tramoNombre,
                    tramoTono,
                    aprobada,
                    entra));
        }

        String promedioTexto = "—";
        String promedioTono = "";
        String tramoNombre = "";
        String sumaTexto = conNota > 0 ? String.format(Locale.US, "%.2f", suma) : "—";
        String leyenda;
        if (conNota > 0) {
            double promedio = Math.round((suma / conNota) * 100.0) / 100.0;
            promedioTexto = String.format(Locale.US, "%.2f", promedio);
            VistaEscala.Tramo tramo = escala.tramo(promedio);
            promedioTono = tramo.tono();
            tramoNombre = tramo.nombre();
            StringBuilder sb = new StringBuilder();
            sb.append("Promedio simple de ")
                    .append(conNota == 1 ? "1 materia con calificación" : conNota + " materias con calificación")
                    .append(" en este período: ")
                    .append(sumaTexto).append(" ÷ ").append(conNota).append(" = ").append(promedioTexto).append(".");
            if (conNota < filas.size()) {
                sb.append(" Las materias sin calificación aún no se incluyen en el promedio.");
            }
            leyenda = sb.toString();
        } else {
            leyenda = "Aún no hay materias con calificación en este período para calcular el promedio general.";
        }

        String codigoPeriodo = ctx.periodo().getCodigo() == null || ctx.periodo().getCodigo().isBlank()
                ? "Período" : ctx.periodo().getCodigo().trim();

        return new ResumenPromedioGeneral(
                codigoPeriodo,
                escala,
                promedioTexto,
                promedioTono,
                tramoNombre,
                filas.size(),
                conNota,
                aprobadas,
                enRiesgo,
                sumaTexto,
                materias,
                leyenda);
    }

    public Asistencia asistencia(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            return new Asistencia(ctx.header(), ctx.periodos(), ctx.periodoId(), 0, 0, 0, 0, List.of(), ctx.aviso());
        }
        List<Object[]> filas = asistenciaRepository.findRegistroDeEstudiante(
                direccionId, ctx.estudiante().getId(), ctx.periodo().getFechaInicio(), ctx.periodo().getFechaFin());
        List<FilaAsistencia> registros = new ArrayList<>(filas.size());
        int presentes = 0;
        int ausencias = 0;
        int tardias = 0;
        for (Object[] fila : filas) {
            LocalDate fecha = (LocalDate) fila[0];
            int leccion = ((Number) fila[1]).intValue();
            EstadoAsistencia estado = (EstadoAsistencia) fila[2];
            String materia = fila[3] == null ? "" : ((String) fila[3]).trim();
            String observacion = fila[4] == null ? "" : ((String) fila[4]).trim();
            String docente = fila[5] == null ? "" : ((String) fila[5]).trim();
            if (estado == EstadoAsistencia.PRESENTE) {
                presentes++;
            } else if (estado == EstadoAsistencia.AUSENTE || estado == EstadoAsistencia.JUSTIFICADA) {
                ausencias++;
            } else if (estado == EstadoAsistencia.TARDIA || estado == EstadoAsistencia.TARDIA_JUSTIFICADA) {
                tardias++;
            }
            registros.add(new FilaAsistencia(
                    fecha == null ? "" : FECHA.format(fecha),
                    materia,
                    leccion,
                    etiquetaAsistencia(estado),
                    claseAsistencia(estado),
                    observacion,
                    docente));
        }
        return new Asistencia(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                registros.size(),
                presentes,
                ausencias,
                tardias,
                registros,
                null);
    }

    public Llamadas llamadas(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            return new Llamadas(ctx.header(), ctx.periodos(), ctx.periodoId(), 0, 0, 0, 0, List.of(), ctx.aviso());
        }
        List<IncidenteConducta> incidentes = incidenteRepository.findDeEstudianteEnPeriodo(
                direccionId, ctx.periodo().getId(), ctx.estudiante().getId(), TipoIncidente.LLAMADA_ATENCION);
        int pendientes = 0;
        int enProceso = 0;
        int resueltas = 0;
        List<NotasLlamadaDetalle> registros = new ArrayList<>(incidentes.size());
        for (IncidenteConducta inc : incidentes) {
            EstadoIncidente estado = inc.getEstado() == null ? EstadoIncidente.PENDIENTE : inc.getEstado();
            if (estado == EstadoIncidente.PENDIENTE) {
                pendientes++;
            } else if (estado == EstadoIncidente.EN_PROCESO) {
                enProceso++;
            } else if (estado == EstadoIncidente.RESUELTO) {
                resueltas++;
            }
            String docente = inc.getRegistradoPor() == null || inc.getRegistradoPor().getNombre() == null
                    ? "" : inc.getRegistradoPor().getNombre().trim();
            String descripcion = inc.getDescripcion() == null ? "" : inc.getDescripcion().trim();
            registros.add(new NotasLlamadaDetalle(
                    inc.getFecha() == null ? "" : FECHA.format(inc.getFecha()),
                    inc.getMotivo(),
                    descripcion,
                    docente,
                    etiquetaEstado(estado),
                    claseEstado(estado)));
        }
        return new Llamadas(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                registros.size(),
                pendientes,
                enProceso,
                resueltas,
                registros,
                null);
    }

    public Boletas boletas(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            return new Boletas(ctx.header(), ctx.periodos(), ctx.periodoId(), 0, 0, 0, 0, List.of(), ctx.aviso());
        }
        List<IncidenteConducta> incidentes = incidenteRepository.findDeEstudianteEnPeriodo(
                direccionId, ctx.periodo().getId(), ctx.estudiante().getId(), TipoIncidente.BOLETA);
        int puntosTotal = 0;
        int pendientes = 0;
        int resueltas = 0;
        List<NotasBoletaDetalle> registros = new ArrayList<>(incidentes.size());
        for (IncidenteConducta inc : incidentes) {
            EstadoIncidente estado = inc.getEstado() == null ? EstadoIncidente.PENDIENTE : inc.getEstado();
            if (estado == EstadoIncidente.PENDIENTE || estado == EstadoIncidente.EN_PROCESO) {
                pendientes++;
            } else if (estado == EstadoIncidente.RESUELTO) {
                resueltas++;
            }
            int pts = inc.getPuntosDescontados() == null ? 0 : inc.getPuntosDescontados();
            puntosTotal += pts;
            String docente = inc.getRegistradoPor() == null || inc.getRegistradoPor().getNombre() == null
                    ? "" : inc.getRegistradoPor().getNombre().trim();
            String descripcion = inc.getDescripcion() == null ? "" : inc.getDescripcion().trim();
            registros.add(new NotasBoletaDetalle(
                    inc.getFecha() == null ? "" : FECHA.format(inc.getFecha()),
                    inc.getMotivo(),
                    pts,
                    descripcion,
                    docente,
                    etiquetaEstado(estado),
                    claseEstado(estado)));
        }
        return new Boletas(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                registros.size(),
                puntosTotal,
                pendientes,
                resueltas,
                registros,
                null);
    }

    public Apelaciones apelaciones(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoId) {
        Contexto ctx = resolverContexto(direccionId, usuarioId, roles, estudianteSeleccionadoId, periodoId);
        if (ctx.aviso() != null) {
            return new Apelaciones(ctx.header(), ctx.periodos(), ctx.periodoId(), 0, 0, 0, 0, List.of(), ctx.aviso());
        }
        List<IncidenteConducta> apelados = incidenteRepository.findDeEstudianteEnPeriodoPorEstado(
                direccionId, ctx.periodo().getId(), ctx.estudiante().getId(), EstadoIncidente.APELADO);
        int boletas = 0;
        int llamadas = 0;
        int puntos = 0;
        List<FilaApelacion> registros = new ArrayList<>(apelados.size());
        for (IncidenteConducta inc : apelados) {
            boolean esBoleta = inc.getTipo() == TipoIncidente.BOLETA;
            int pts = inc.getPuntosDescontados() == null ? 0 : inc.getPuntosDescontados();
            if (esBoleta) {
                boletas++;
                puntos += pts;
            } else {
                llamadas++;
            }
            String docente = inc.getRegistradoPor() == null || inc.getRegistradoPor().getNombre() == null
                    ? "" : inc.getRegistradoPor().getNombre().trim();
            String descripcion = inc.getDescripcion() == null ? "" : inc.getDescripcion().trim();
            registros.add(new FilaApelacion(
                    inc.getFecha() == null ? "" : FECHA.format(inc.getFecha()),
                    esBoleta ? "Boleta" : "Llamada de atención",
                    esBoleta ? "boleta" : "llamada",
                    inc.getMotivo(),
                    pts,
                    descripcion,
                    docente,
                    "En revisión",
                    "revision"));
        }
        return new Apelaciones(
                ctx.header(),
                ctx.periodos(),
                ctx.periodoId(),
                registros.size(),
                boletas,
                llamadas,
                puntos,
                registros,
                null);
    }

    // ── Resolución de estudiante y período ───────────────────────────────────

    private record Contexto(
            Usuario estudiante,
            EstudianteHeader header,
            PeriodoAcademico periodo,
            Long periodoId,
            List<PeriodoItem> periodos,
            String aviso) {
    }

    private Contexto resolverContexto(Long direccionId, Long usuarioId, Collection<String> roles,
            Long estudianteSeleccionadoId, Long periodoSolicitadoId) {
        List<PeriodoAcademico> todosPeriodos = periodoRepository.findByDireccionIdOrderByFechaInicioDesc(direccionId);
        PeriodoAcademico periodo = resolverPeriodo(todosPeriodos, periodoSolicitadoId);
        List<PeriodoItem> itemsPeriodo = periodosOrdenados(todosPeriodos, periodo);
        Long periodoId = periodo == null ? null : periodo.getId();

        List<Usuario> permitidos = estudiantesPermitidos(direccionId, usuarioId, roles);
        if (permitidos.isEmpty()) {
            String aviso = roles != null && roles.contains("ROLE_PADRE") && !roles.contains("ROLE_ADMIN")
                    ? "No tiene estudiantes asociados en esta dirección."
                    : "No hay estudiantes activos en esta dirección.";
            return new Contexto(null, null, periodo, periodoId, itemsPeriodo, aviso);
        }
        Usuario estudiante = elegirEstudiante(permitidos, estudianteSeleccionadoId);
        EstudianteHeader header = headerDe(estudiante);
        if (periodo == null) {
            return new Contexto(estudiante, header, null, null, List.of(),
                    "No hay períodos académicos configurados en esta dirección.");
        }
        return new Contexto(estudiante, header, periodo, periodoId, itemsPeriodo, null);
    }

    private List<Usuario> estudiantesPermitidos(Long direccionId, Long usuarioId, Collection<String> roles) {
        if (direccionId == null || usuarioId == null || roles == null) {
            return List.of();
        }
        if (roles.contains("ROLE_ADMIN")) {
            return usuarioRepository.findEstudiantesActivosConNivel(direccionId, null, null);
        }
        if (roles.contains("ROLE_PADRE")) {
            return usuarioRepository.findEstudiantesActivosDePadreEnDireccion(usuarioId, direccionId);
        }
        if (roles.contains("ROLE_ESTUDIANTE")) {
            return usuarioRepository.findEstudianteActivoConNivel(usuarioId, direccionId)
                    .map(List::of)
                    .orElse(List.of());
        }
        return List.of();
    }

    private static Usuario elegirEstudiante(List<Usuario> candidatos, Long seleccionadoId) {
        if (candidatos.isEmpty()) {
            return null;
        }
        if (seleccionadoId != null) {
            for (Usuario u : candidatos) {
                if (seleccionadoId.equals(u.getId())) {
                    return u;
                }
            }
        }
        return candidatos.get(0);
    }

    private static PeriodoAcademico resolverPeriodo(List<PeriodoAcademico> periodos, Long solicitadoId) {
        if (periodos == null || periodos.isEmpty()) {
            return null;
        }
        if (solicitadoId != null) {
            for (PeriodoAcademico p : periodos) {
                if (solicitadoId.equals(p.getId())) {
                    return p;
                }
            }
        }
        return periodos.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActivo()))
                .findFirst()
                .orElse(periodos.get(0));
    }

    private static List<PeriodoItem> periodosOrdenados(List<PeriodoAcademico> todos, PeriodoAcademico seleccionado) {
        if (todos == null || todos.isEmpty()) {
            return List.of();
        }
        Integer anioRef = seleccionado != null && seleccionado.getFechaInicio() != null
                ? seleccionado.getFechaInicio().getYear()
                : null;
        List<PeriodoAcademico> filtrados = anioRef == null ? todos
                : todos.stream()
                        .filter(p -> p.getFechaInicio() != null && p.getFechaInicio().getYear() == anioRef)
                        .toList();
        if (filtrados.isEmpty()) {
            filtrados = todos;
        }
        return filtrados.stream()
                .sorted(Comparator.comparing(PeriodoAcademico::getFechaInicio,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(p -> new PeriodoItem(
                        p.getId(),
                        p.getCodigo() == null || p.getCodigo().isBlank() ? "Período" : p.getCodigo(),
                        seleccionado != null && seleccionado.getId().equals(p.getId())))
                .toList();
    }

    private VistaEscala escalaDe(Long direccionId, Usuario estudiante) {
        NivelAcademico nivel = estudiante == null ? null : estudiante.getNivelAcademico();
        CicloEducativo ciclo = nivel == null ? null : nivel.getCicloEfectivo();
        return escalaNotasService.vista(direccionId, ciclo);
    }

    private static EstudianteHeader headerDe(Usuario u) {
        return new EstudianteHeader(
                u.getId(),
                nombreDe(u),
                iniciales(u.getNombre()),
                u.getCedula() == null ? "" : u.getCedula().trim(),
                seccionDe(u));
    }

    private static String nombreDe(Usuario u) {
        if (u == null || u.getNombre() == null || u.getNombre().isBlank()) {
            return "Estudiante";
        }
        return u.getNombre().trim();
    }

    private static String seccionDe(Usuario u) {
        if (u == null || u.getNivelAcademico() == null) {
            return "";
        }
        NivelAcademico n = u.getNivelAcademico();
        if (n.getGrado() != null && n.getSeccion() != null) {
            return n.getNombreCompleto();
        }
        return "";
    }

    private static String iniciales(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return "E";
        }
        String[] partes = nombre.trim().split("\\s+");
        if (partes.length == 1) {
            return partes[0].substring(0, Math.min(2, partes[0].length())).toUpperCase(Locale.ROOT);
        }
        return (partes[0].substring(0, 1) + partes[1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }

    private static String etiquetaAsistencia(EstadoAsistencia estado) {
        if (estado == null) {
            return "Sin registro";
        }
        return switch (estado) {
            case PRESENTE -> "Presente";
            case JUSTIFICADA -> "Ausencia justificada";
            case AUSENTE -> "Ausencia injustificada";
            case TARDIA_JUSTIFICADA -> "Tardía justificada";
            case TARDIA -> "Tardía injustificada";
        };
    }

    private static String claseAsistencia(EstadoAsistencia estado) {
        if (estado == null) {
            return "vacio";
        }
        return switch (estado) {
            case PRESENTE -> "presente";
            case JUSTIFICADA -> "justificada";
            case AUSENTE -> "injustificada";
            case TARDIA_JUSTIFICADA -> "tardia-justificada";
            case TARDIA -> "tardia";
        };
    }

    private static String etiquetaEstado(EstadoIncidente estado) {
        return switch (estado) {
            case PENDIENTE -> "Pendiente";
            case EN_PROCESO -> "En proceso";
            case RESUELTO -> "Resuelto";
            case APELADO -> "Apelado";
        };
    }

    private static String claseEstado(EstadoIncidente estado) {
        return switch (estado) {
            case PENDIENTE -> "pendiente";
            case EN_PROCESO -> "enproceso";
            case RESUELTO -> "resuelto";
            case APELADO -> "apelado";
        };
    }
}
