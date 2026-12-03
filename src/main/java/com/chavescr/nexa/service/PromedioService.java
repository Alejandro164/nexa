package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.FilaPromedio;
import com.chavescr.nexa.entity.AsistenciaEstudiante;
import com.chavescr.nexa.entity.ClaveComponente;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.ResultadoComponente;
import com.chavescr.nexa.entity.TipoComponente;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.AsistenciaEstudianteRepository;
import com.chavescr.nexa.repository.MateriaRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.PeriodoAcademicoRepository;
import com.chavescr.nexa.repository.ResultadoComponenteRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional(readOnly = true)
public class PromedioService {

    private final UsuarioRepository usuarioRepository;
    private final NivelAcademicoRepository nivelRepository;
    private final MateriaRepository materiaRepository;
    private final PeriodoAcademicoRepository periodoRepository;
    private final ResultadoComponenteRepository resultadoRepository;
    private final AsistenciaEstudianteRepository asistenciaRepository;
    private final ComponenteEvaluacionService componenteEvaluacionService;
    private final ComponenteService componenteService;
    private final RebajaConductaService rebajaConductaService;
    private final SubgrupoService subgrupoService;

    public PromedioService(UsuarioRepository usuarioRepository, NivelAcademicoRepository nivelRepository,
            MateriaRepository materiaRepository, PeriodoAcademicoRepository periodoRepository,
            ResultadoComponenteRepository resultadoRepository, AsistenciaEstudianteRepository asistenciaRepository,
            ComponenteEvaluacionService componenteEvaluacionService, ComponenteService componenteService,
            RebajaConductaService rebajaConductaService, SubgrupoService subgrupoService) {
        this.usuarioRepository = usuarioRepository;
        this.nivelRepository = nivelRepository;
        this.materiaRepository = materiaRepository;
        this.periodoRepository = periodoRepository;
        this.resultadoRepository = resultadoRepository;
        this.asistenciaRepository = asistenciaRepository;
        this.componenteEvaluacionService = componenteEvaluacionService;
        this.componenteService = componenteService;
        this.rebajaConductaService = rebajaConductaService;
        this.subgrupoService = subgrupoService;
    }

    public List<NivelAcademico> listarNivelesActivos(Long direccionId) {
        return nivelRepository.findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
    }

    public List<Materia> listarMateriasActivas(Long direccionId) {
        return materiaRepository.findByDireccionIdAndActivoTrueOrderByNombreAsc(direccionId);
    }

    /** El período activo más reciente de la dirección (o null si no hay ninguno). */
    public PeriodoAcademico periodoActual(Long direccionId) {
        return periodoRepository.findByDireccionIdAndActivoTrueOrderByFechaInicioDesc(direccionId)
                .stream().findFirst().orElse(null);
    }

    /**
     * Si en la institución las ausencias y tardías rebajan la conducta, la asistencia no se calcula
     * y el promedio final se reparte solo entre los componentes.
     */
    public List<FilaPromedio> calcularPromedio(Long direccionId, Long nivelId, Long materiaId,
            List<TipoComponente> tipos) {
        return calcularPromedio(direccionId, nivelId, materiaId, tipos, null);
    }

    public List<FilaPromedio> calcularPromedio(Long direccionId, Long nivelId, Long materiaId,
            List<TipoComponente> tipos, Long docenteId) {
        PeriodoAcademico periodo = periodoActual(direccionId);
        if (periodo == null) {
            return List.of();
        }
        Long periodoId = periodo.getId();
        boolean conAsistencia = rebajaConductaService.asistenciaRebajaComponente(direccionId);
        CalculoRebaja calculo = conAsistencia ? rebajaConductaService.calculo(direccionId) : null;

        List<Usuario> seccion = usuarioRepository.findEstudiantesActivosByNivelId(nivelId);
        List<Usuario> estudiantes = docenteId == null
                ? subgrupoService.deMateria(direccionId, periodoId, nivelId, materiaId, seccion)
                : subgrupoService.deMateria(direccionId, periodoId, nivelId, materiaId, docenteId, seccion);

        Map<Long, List<ResultadoComponente>> resultadosPorEstudiante = resultadoRepository
                .findByComponente_Direccion_IdAndComponente_Nivel_IdAndComponente_Materia_IdAndPeriodo_Id(
                        direccionId, nivelId, materiaId, periodoId)
                .stream().collect(Collectors.groupingBy(r -> r.getEstudiante().getId()));

        int[] distribucion = componenteEvaluacionService.pesosDeMateria(direccionId, materiaId);
        List<TipoComponente> columnas = tipos == null ? List.of() : tipos;
        Map<ClaveComponente, Map<Long, Double>> pesos = pesosDe(direccionId, nivelId, materiaId, periodoId, columnas);

        return estudiantes.stream()
                .map(est -> calcularFila(est, periodo, materiaId, direccionId,
                        resultadosPorEstudiante.getOrDefault(est.getId(), List.of()), distribucion, columnas, pesos,
                        calculo))
                .toList();
    }

    private Map<ClaveComponente, Map<Long, Double>> pesosDe(Long direccionId, Long nivelId, Long materiaId,
            Long periodoId, List<TipoComponente> tipos) {
        Map<ClaveComponente, Map<Long, Double>> pesos = new EnumMap<>(ClaveComponente.class);
        for (TipoComponente tipo : tipos) {
            if (tipo.getClave() == null || pesos.containsKey(tipo.getClave())) {
                continue;
            }
            Long periodoDelTipo = tipo.getClave() == ClaveComponente.PROYECTO
                    || tipo.getClave() == ClaveComponente.EXAMEN ? periodoId : null;
            pesos.put(tipo.getClave(), componenteService.calcularPesosEfectivos(
                    componenteService.listar(direccionId, tipo.getClave(), nivelId, materiaId, periodoDelTipo)));
        }
        return pesos;
    }

    private FilaPromedio calcularFila(Usuario estudiante, PeriodoAcademico periodo, Long materiaId,
            Long direccionId, List<ResultadoComponente> resultados, int[] distribucion,
            List<TipoComponente> tipos, Map<ClaveComponente, Map<Long, Double>> pesos, CalculoRebaja calculo) {
        List<Double> notas = new ArrayList<>();
        for (TipoComponente tipo : tipos) {
            if (tipo.getClave() == null) {
                notas.add(null);
                continue;
            }
            notas.add(promedioDe(resultados, tipo.getClave(), pesos.getOrDefault(tipo.getClave(), Map.of())));
        }

        Integer asistenciaScore = calculo == null
                ? null
                : calcularAsistencia(direccionId, estudiante.getId(), materiaId, periodo, calculo);
        Double promedioFinal = promedioFinal(distribucion, tipos, notas, asistenciaScore);
        return new FilaPromedio(estudiante, notas, asistenciaScore, promedioFinal);
    }

    /** Nota del rubro según el porcentaje de ausencias injustificadas sobre las lecciones registradas (art. 37). */
    private Integer calcularAsistencia(Long direccionId, Long estudianteId, Long materiaId,
            PeriodoAcademico periodo, CalculoRebaja calculo) {
        List<AsistenciaEstudiante> registros = asistenciaRepository
                .findByDireccionIdAndEstudianteIdAndMateriaIdAndFechaBetween(direccionId, estudianteId,
                        materiaId, periodo.getFechaInicio(), periodo.getFechaFin());
        if (registros.isEmpty()) {
            return null;
        }
        int[] conteo = new int[4];
        for (AsistenciaEstudiante registro : registros) {
            CalculoRebaja.sumar(conteo, registro.getEstado(), 1);
        }
        return calculo.notaAsistencia(conteo, registros.size());
    }

    private Double promedioDe(List<ResultadoComponente> resultados, ClaveComponente clave, Map<Long, Double> pesos) {
        return promedioPonderado(resultados.stream()
                .filter(r -> r.getComponente().getClave() == clave)
                .map(r -> new double[] { r.getCalificacion(), pesos.getOrDefault(r.getComponente().getId(), 0.0) })
                .toList());
    }

    /** Promedio ponderado (0-100, dos decimales) de una lista de [calificacion, peso]; null si la lista está vacía. */
    private Double promedioPonderado(List<double[]> pares) {
        double sumaPesos = pares.stream().mapToDouble(p -> p[1]).sum();
        if (pares.isEmpty() || sumaPesos <= 0) {
            return null;
        }
        double suma = pares.stream().mapToDouble(p -> p[0] * p[1]).sum();
        return Math.round(suma / sumaPesos * 100) / 100.0;
    }

    /** {@code d}: pesos del componente de evaluación (cotidiano, tareas, proyecto, pruebas, asistencia). */
    private Double promedioFinal(int[] d, List<TipoComponente> tipos, List<Double> notas,
            Integer asistencia) {
        double sumaPonderada = 0;
        double sumaPesos = 0;
        for (int i = 0; i < tipos.size(); i++) {
            Double nota = notas.get(i);
            Integer peso = pesoDe(d, tipos.get(i).getClave());
            if (nota == null || peso == null || peso <= 0) {
                continue;
            }
            sumaPonderada += nota * peso;
            sumaPesos += peso;
        }
        if (asistencia != null) {
            sumaPonderada += asistencia * d[4];
            sumaPesos += d[4];
        }
        if (sumaPesos <= 0) {
            return null;
        }
        return Math.round((sumaPonderada / sumaPesos) * 10) / 10.0;
    }

    private Integer pesoDe(int[] d, ClaveComponente clave) {
        if (clave == null || d == null) {
            return null;
        }
        return switch (clave) {
            case COTIDIANO -> d[0];
            case TAREA -> d[1];
            case PROYECTO -> d[2];
            case EXAMEN -> d[3];
        };
    }
}
