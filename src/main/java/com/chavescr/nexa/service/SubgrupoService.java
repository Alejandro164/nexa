package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.VistaSubgrupos;
import com.chavescr.nexa.dto.VistaSubgrupos.Alumno;
import com.chavescr.nexa.dto.VistaSubgrupos.Franja;
import com.chavescr.nexa.dto.VistaSubgrupos.MateriaEspecial;
import com.chavescr.nexa.dto.VistaSubgrupos.Opcion;
import com.chavescr.nexa.entity.DiaLaboral;
import com.chavescr.nexa.entity.HorarioLeccion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.SubgrupoEstudiante;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.HorarioLeccionRepository;
import com.chavescr.nexa.repository.SubgrupoEstudianteRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

/**
 * La sección ya relaciona al estudiante con el horario. Si una lección tiene varias materias,
 * aquí se guarda a cuál de esas lecciones asiste. La misma combinación, repetida en la semana,
 * comparte la elección.
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class SubgrupoService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final ConfiguracionAcademicaService academica;
    private final HorarioLeccionRepository horarioRepository;
    private final SubgrupoEstudianteRepository asignacionRepository;
    private final UsuarioRepository usuarioRepository;

    public SubgrupoService(ConfiguracionAcademicaService academica, HorarioLeccionRepository horarioRepository,
            SubgrupoEstudianteRepository asignacionRepository, UsuarioRepository usuarioRepository) {
        this.academica = academica;
        this.horarioRepository = horarioRepository;
        this.asignacionRepository = asignacionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public VistaSubgrupos consultar(Long direccionId, Long periodoId, Long nivelId, String abierta) {
        List<PeriodoAcademico> periodos = academica.listarPeriodosActivos(direccionId);
        List<NivelAcademico> niveles = academica.listarNivelesActivos(direccionId);
        Long periodo = elegir(periodos, periodoId, PeriodoAcademico::getId);
        Long nivel = elegir(niveles, nivelId, NivelAcademico::getId);
        if (periodo == null || nivel == null) {
            return new VistaSubgrupos(periodos, niveles, periodo, nivel, null, 0, List.of(), null, false);
        }
        NivelAcademico seccion = niveles.stream().filter(item -> item.getId().equals(nivel)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Nivel no encontrado"));
        List<String> dias = academica.obtenerConfiguracion(direccionId).getDias();
        List<Usuario> estudiantes = usuarioRepository.findEstudiantesActivosConNivel(direccionId, null, nivel);
        Map<Long, Set<Long>> leccionesPorEstudiante = leccionesPorEstudiante(direccionId, periodo, nivel);
        List<Franja> franjas = franjas(direccionId, periodo, nivel, dias, estudiantes, leccionesPorEstudiante);
        String abiertaValida = franjas.stream().anyMatch(franja -> franja.clave().equals(abierta)) ? abierta : null;
        return new VistaSubgrupos(periodos, niveles, periodo, nivel, seccion.getNombreCompleto(),
                estudiantes.size(), franjas, abiertaValida, true);
    }

    public VistaSubgrupos asignar(Long direccionId, Long periodoId, Long nivelId, Long estudianteId,
            Long leccionId, String bloque) {
        if (estudianteId == null || periodoId == null || nivelId == null) {
            throw new IllegalArgumentException("Faltan datos para guardar el subgrupo");
        }
        Usuario estudiante = usuarioRepository.findEstudianteActivoConNivel(estudianteId, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("El estudiante no pertenece a esta dirección"));
        if (estudiante.getNivelAcademico() == null || !nivelId.equals(estudiante.getNivelAcademico().getId())) {
            throw new IllegalArgumentException("El estudiante no pertenece a esta sección");
        }
        List<HorarioLeccion> lecciones = horarioRepository.findConsultaPorNivel(direccionId, periodoId, nivelId);
        if (leccionId == null) {
            quitar(estudianteId, lecciones, bloque);
            return consultar(direccionId, periodoId, nivelId, bloque);
        }
        HorarioLeccion elegida = lecciones.stream().filter(leccion -> leccion.getId().equals(leccionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Esa materia no está en el horario de la sección"));
        String clave = guardar(estudiante, elegida, lecciones);
        return consultar(direccionId, periodoId, nivelId, clave);
    }

    /** Horario del estudiante: en una lección partida solo ve la materia que le toca. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<HorarioLeccion> paraEstudiante(Long estudianteId, List<HorarioLeccion> lecciones) {
        if (lecciones.isEmpty()) {
            return lecciones;
        }
        Set<Long> asignadas = new HashSet<>(asignacionRepository.findLeccionIdsByEstudianteId(estudianteId));
        List<HorarioLeccion> visibles = new ArrayList<>();
        for (List<HorarioLeccion> slot : porSlot(lecciones).values()) {
            if (slot.size() < 2) {
                visibles.addAll(slot);
            } else {
                slot.stream().filter(leccion -> asignadas.contains(leccion.getId())).forEach(visibles::add);
            }
        }
        return visibles;
    }

    /**
     * Lista de la materia. Si esa materia solo existe dentro de lecciones partidas,
     * entran los estudiantes asignados a ella. Si también se da sola, entra toda la sección.
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> deMateria(Long direccionId, Long periodoId, Long nivelId, Long materiaId,
            List<Usuario> seccion) {
        return deMateria(direccionId, periodoId, nivelId, materiaId, null, seccion);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> deMateria(Long direccionId, Long periodoId, Long nivelId, Long materiaId,
            Long docenteId, List<Usuario> seccion) {
        if (periodoId == null || materiaId == null || seccion.isEmpty()) {
            return seccion;
        }
        List<HorarioLeccion> lecciones = horarioRepository.findConsultaPorNivel(direccionId, periodoId, nivelId);
        Map<String, List<HorarioLeccion>> slots = porSlot(lecciones);
        List<HorarioLeccion> deLaMateria = lecciones.stream()
                .filter(leccion -> materiaId.equals(leccion.getMateria().getId()))
                .filter(leccion -> docenteId == null
                        || (leccion.getDocente() != null && docenteId.equals(leccion.getDocente().getId())))
                .toList();
        if (deLaMateria.isEmpty()) {
            return seccion;
        }
        boolean soloEnSubgrupo = deLaMateria.stream().allMatch(leccion -> slots.get(slot(leccion)).size() >= 2);
        if (!soloEnSubgrupo) {
            return seccion;
        }
        Set<Long> alumnos = new HashSet<>(asignacionRepository.findEstudianteIdsByLeccionIdIn(
                deLaMateria.stream().map(HorarioLeccion::getId).toList()));
        return seccion.stream().filter(estudiante -> alumnos.contains(estudiante.getId())).toList();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean asiste(Long estudianteId, Long direccionId, Long periodoId, Long nivelId, Long materiaId) {
        if (periodoId == null || materiaId == null) {
            return true;
        }
        List<HorarioLeccion> lecciones = horarioRepository.findConsultaPorNivel(direccionId, periodoId, nivelId);
        Map<String, List<HorarioLeccion>> slots = porSlot(lecciones);
        List<HorarioLeccion> deLaMateria = lecciones.stream()
                .filter(leccion -> materiaId.equals(leccion.getMateria().getId()))
                .toList();
        if (deLaMateria.isEmpty()) {
            return true;
        }
        boolean soloEnSubgrupo = deLaMateria.stream().allMatch(leccion -> slots.get(slot(leccion)).size() >= 2);
        if (!soloEnSubgrupo) {
            return true;
        }
        return asignacionRepository
                .existsByEstudiante_IdAndLeccion_Direccion_IdAndLeccion_Periodo_IdAndLeccion_Nivel_IdAndLeccion_Materia_Id(
                        estudianteId, direccionId, periodoId, nivelId, materiaId);
    }

    /** Pase de lista: la materia del subgrupo solo ve a sus estudiantes, también si el día no coincide con el bloque. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> paraAsistencia(Long direccionId, Long periodoId, Long nivelId, LocalDate fecha,
            Integer numeroLeccion, Long materiaId, List<Usuario> seccion) {
        return paraAsistencia(direccionId, periodoId, nivelId, fecha, numeroLeccion, materiaId, null, seccion);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Usuario> paraAsistencia(Long direccionId, Long periodoId, Long nivelId, LocalDate fecha,
            Integer numeroLeccion, Long materiaId, Long docenteId, List<Usuario> seccion) {
        if (periodoId == null || materiaId == null || seccion.isEmpty()) {
            return seccion;
        }
        List<HorarioLeccion> lecciones = horarioRepository.findConsultaPorNivel(direccionId, periodoId, nivelId);
        Map<String, List<HorarioLeccion>> slots = porSlot(lecciones);
        List<HorarioLeccion> deLaMateria = lecciones.stream()
                .filter(leccion -> materiaId.equals(leccion.getMateria().getId()))
                .filter(leccion -> docenteId == null
                        || (leccion.getDocente() != null && docenteId.equals(leccion.getDocente().getId())))
                .toList();
        boolean exclusiva = !deLaMateria.isEmpty()
                && deLaMateria.stream().allMatch(leccion -> slots.get(slot(leccion)).size() >= 2);
        String dia = dia(fecha);
        List<HorarioLeccion> slotHoy = dia == null || numeroLeccion == null
                ? List.of()
                : slots.getOrDefault(numeroLeccion + "-" + dia, List.of());
        List<HorarioLeccion> delSlot = slotHoy.stream()
                .filter(leccion -> materiaId.equals(leccion.getMateria().getId()))
                .filter(leccion -> docenteId == null
                        || (leccion.getDocente() != null && docenteId.equals(leccion.getDocente().getId())))
                .toList();
        boolean horaPartida = slotHoy.size() >= 2 && !delSlot.isEmpty();
        if (!exclusiva && !horaPartida) {
            return seccion;
        }
        List<Long> leccionIds = (horaPartida ? delSlot : deLaMateria).stream()
                .map(HorarioLeccion::getId)
                .toList();
        Set<Long> alumnos = new HashSet<>(asignacionRepository.findEstudianteIdsByLeccionIdIn(leccionIds));
        return seccion.stream().filter(estudiante -> alumnos.contains(estudiante.getId())).toList();
    }

    private String guardar(Usuario estudiante, HorarioLeccion elegida, List<HorarioLeccion> lecciones) {
        Map<String, List<List<HorarioLeccion>>> combinaciones = combinaciones(lecciones, List.of());
        String clave = combinaciones.entrySet().stream()
                .filter(entrada -> entrada.getValue().stream()
                        .anyMatch(slot -> slot.stream().anyMatch(leccion -> leccion.getId().equals(elegida.getId()))))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Esa lección no divide el grupo"));
        for (List<HorarioLeccion> slot : combinaciones.get(clave)) {
            reemplazar(estudiante, slot, elegida);
        }
        return clave;
    }

    private void quitar(Long estudianteId, List<HorarioLeccion> lecciones, String bloque) {
        List<List<HorarioLeccion>> slots = combinaciones(lecciones, List.of()).get(bloque);
        if (slots == null) {
            throw new IllegalArgumentException("Esa combinación de materias ya no está en el horario");
        }
        List<Long> ids = slots.stream().flatMap(Collection::stream).map(HorarioLeccion::getId).toList();
        if (!ids.isEmpty()) {
            asignacionRepository.deleteByEstudiante_IdAndLeccion_IdIn(estudianteId, ids);
        }
    }

    private void reemplazar(Usuario estudiante, List<HorarioLeccion> slot, HorarioLeccion elegida) {
        List<Long> ids = slot.stream().map(HorarioLeccion::getId).toList();
        asignacionRepository.deleteByEstudiante_IdAndLeccion_IdIn(estudiante.getId(), ids);
        asignacionRepository.flush();
        boolean porDocente = tieneMateriaRepetida(slot);
        String objetivo = claveOpcion(elegida, porDocente);
        HorarioLeccion destino = slot.stream()
                .filter(leccion -> objetivo.equals(claveOpcion(leccion, porDocente)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Esa materia no forma parte de esta lección"));
        SubgrupoEstudiante asignacion = new SubgrupoEstudiante();
        asignacion.setEstudiante(estudiante);
        asignacion.setLeccion(destino);
        asignacionRepository.save(asignacion);
    }

    private List<Franja> franjas(Long direccionId, Long periodoId, Long nivelId, List<String> dias,
            List<Usuario> estudiantes, Map<Long, Set<Long>> leccionesPorEstudiante) {
        List<HorarioLeccion> lecciones = horarioRepository.findConsultaPorNivel(direccionId, periodoId, nivelId);
        List<Franja> franjas = new ArrayList<>();
        for (Map.Entry<String, List<List<HorarioLeccion>>> combinacion : combinaciones(lecciones, dias).entrySet()) {
            franjas.add(franja(direccionId, combinacion.getKey(), combinacion.getValue(), estudiantes,
                    leccionesPorEstudiante));
        }
        return franjas;
    }

    private Franja franja(Long direccionId, String clave, List<List<HorarioLeccion>> slots, List<Usuario> estudiantes,
            Map<Long, Set<Long>> leccionesPorEstudiante) {
        boolean porDocente = slots.stream().anyMatch(SubgrupoService::tieneMateriaRepetida);
        Map<String, OpcionBuilder> porOpcion = new LinkedHashMap<>();
        List<String> horarios = new ArrayList<>();
        for (List<HorarioLeccion> slot : slots) {
            horarios.add(horario(slot.get(0)));
            for (HorarioLeccion leccion : slot) {
                String claveOp = claveOpcion(leccion, porDocente);
                OpcionBuilder opcion = porOpcion.computeIfAbsent(claveOp, k -> new OpcionBuilder(leccion, claveOp));
                if (leccion.getAula() != null) {
                    opcion.aulas.add(leccion.getAula().getNombre());
                }
                if (leccion.getDocente() != null) {
                    opcion.docentes.add(leccion.getDocente().getNombre());
                }
            }
        }
        List<OpcionBuilder> opciones = new ArrayList<>(porOpcion.values());
        opciones.sort(Comparator.comparing((OpcionBuilder opcion) -> opcion.nombre, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(opcion -> opcion.docenteNombre, String.CASE_INSENSITIVE_ORDER));
        Map<Long, Long> conteoPorMateria = opciones.stream()
                .collect(Collectors.groupingBy(opcion -> opcion.materiaId, Collectors.counting()));
        Map<String, Long> leccionDeOpcion = new HashMap<>();
        Set<Long> materiasDelBloque = new HashSet<>();
        List<Opcion> columnas = new ArrayList<>();
        Map<Long, List<Alumno>> alumnos = new HashMap<>();
        for (OpcionBuilder opcion : opciones) {
            leccionDeOpcion.put(opcion.clave, opcion.leccionId);
            materiasDelBloque.add(opcion.materiaId);
            alumnos.put(opcion.leccionId, new ArrayList<>());
            boolean repetida = conteoPorMateria.getOrDefault(opcion.materiaId, 0L) > 1;
            String etiqueta = repetida && !opcion.docenteNombre.isBlank()
                    ? opcion.nombre + " · " + opcion.docenteNombre
                    : opcion.nombre;
            String detalle = repetida
                    ? unir(opcion.aulas)
                    : unir(opcion.aulas) + " · " + unir(opcion.docentes);
            columnas.add(new Opcion(opcion.leccionId, etiqueta, opcion.color, detalle, alumnos.get(opcion.leccionId)));
        }
        List<Alumno> pendientes = new ArrayList<>();
        for (Usuario estudiante : estudiantes) {
            Long leccionId = materiaElegida(estudiante.getId(), slots, leccionesPorEstudiante, leccionDeOpcion,
                    porDocente);
            List<MateriaEspecial> especiales = materiasEspecialesDe(estudiante, direccionId, materiasDelBloque);
            Alumno alumno = new Alumno(estudiante.getId(), estudiante.getNombre(), leccionId, especiales);
            if (leccionId == null) {
                pendientes.add(alumno);
            } else {
                alumnos.get(leccionId).add(alumno);
            }
        }
        return new Franja(clave, titulo(opciones), horarios, estudiantes.size(),
                estudiantes.size() - pendientes.size(), columnas, pendientes);
    }

    private static List<MateriaEspecial> materiasEspecialesDe(Usuario estudiante, Long direccionId,
            Set<Long> materiasDelBloque) {
        if (estudiante == null || estudiante.getMateriasEspeciales() == null || estudiante.getMateriasEspeciales().isEmpty()) {
            return List.of();
        }
        return estudiante.getMateriasEspeciales().stream()
                .filter(m -> m.getDireccion() != null && direccionId.equals(m.getDireccion().getId()))
                .map(m -> new MateriaEspecial(
                        m.getId(),
                        m.getNombre(),
                        colorSeguro(m),
                        materiasDelBloque.contains(m.getId())))
                .sorted(Comparator.comparing(MateriaEspecial::enBloque).reversed()
                        .thenComparing(MateriaEspecial::nombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static String colorSeguro(Materia materia) {
        String color = materia != null ? materia.getColor() : null;
        return color != null && color.matches("^#[0-9a-fA-F]{6}$") ? color : "#2d5a87";
    }

    private static Long materiaElegida(Long estudianteId, List<List<HorarioLeccion>> slots,
            Map<Long, Set<Long>> leccionesPorEstudiante, Map<String, Long> leccionDeOpcion, boolean porDocente) {
        Set<Long> asignadas = leccionesPorEstudiante.getOrDefault(estudianteId, Set.of());
        for (List<HorarioLeccion> slot : slots) {
            for (HorarioLeccion leccion : slot) {
                if (asignadas.contains(leccion.getId())) {
                    return leccionDeOpcion.get(claveOpcion(leccion, porDocente));
                }
            }
        }
        return null;
    }

    private Map<Long, Set<Long>> leccionesPorEstudiante(Long direccionId, Long periodoId, Long nivelId) {
        Map<Long, Set<Long>> mapa = new HashMap<>();
        for (Object[] fila : asignacionRepository.findEstudianteYLeccion(direccionId, periodoId, nivelId)) {
            mapa.computeIfAbsent((Long) fila[0], id -> new HashSet<>()).add((Long) fila[1]);
        }
        return mapa;
    }

    private Map<String, List<List<HorarioLeccion>>> combinaciones(List<HorarioLeccion> lecciones, List<String> dias) {
        List<List<HorarioLeccion>> partidas = new ArrayList<>(porSlot(lecciones).values());
        partidas.removeIf(slot -> slot.size() < 2);
        partidas.sort(Comparator
                .comparingInt((List<HorarioLeccion> slot) -> indice(slot.get(0).getDia(), dias))
                .thenComparingInt(slot -> slot.get(0).getNumeroLeccion()));
        Map<String, List<List<HorarioLeccion>>> grupos = new LinkedHashMap<>();
        for (List<HorarioLeccion> slot : partidas) {
            grupos.computeIfAbsent(claveDe(slot), clave -> new ArrayList<>()).add(slot);
        }
        return grupos;
    }

    private static Map<String, List<HorarioLeccion>> porSlot(List<HorarioLeccion> lecciones) {
        Map<String, List<HorarioLeccion>> slots = new LinkedHashMap<>();
        for (HorarioLeccion leccion : lecciones) {
            slots.computeIfAbsent(slot(leccion), clave -> new ArrayList<>()).add(leccion);
        }
        return slots;
    }

    private static String slot(HorarioLeccion leccion) {
        return leccion.getNumeroLeccion() + "-" + leccion.getDia();
    }

    private static String claveDe(List<HorarioLeccion> slot) {
        boolean porDocente = tieneMateriaRepetida(slot);
        return slot.stream().map(leccion -> claveOpcion(leccion, porDocente)).sorted()
                .collect(Collectors.joining("-"));
    }

    private static boolean tieneMateriaRepetida(List<HorarioLeccion> slot) {
        Set<Long> vistas = new HashSet<>();
        for (HorarioLeccion leccion : slot) {
            if (!vistas.add(leccion.getMateria().getId())) {
                return true;
            }
        }
        return false;
    }

    private static String claveOpcion(HorarioLeccion leccion, boolean porDocente) {
        Long materiaId = leccion.getMateria().getId();
        if (!porDocente) {
            return String.valueOf(materiaId);
        }
        Long docenteId = leccion.getDocente() != null ? leccion.getDocente().getId() : 0L;
        return materiaId + ":" + docenteId;
    }

    private static String titulo(List<OpcionBuilder> opciones) {
        if (opciones.isEmpty()) {
            return "Subgrupo";
        }
        long materiasDistintas = opciones.stream().map(opcion -> opcion.materiaId).distinct().count();
        if (materiasDistintas == 1 && opciones.size() > 1) {
            return opciones.get(0).nombre + " (" + opciones.size() + " grupos)";
        }
        List<String> nombres = opciones.stream().map(opcion -> opcion.nombre).distinct().toList();
        if (nombres.size() <= 1) {
            return nombres.get(0);
        }
        if (nombres.size() == 2) {
            return nombres.get(0) + " y " + nombres.get(1);
        }
        return String.join(", ", nombres.subList(0, nombres.size() - 1)) + " y " + nombres.get(nombres.size() - 1);
    }

    private static String horario(HorarioLeccion leccion) {
        return DiaLaboral.etiqueta(leccion.getDia()) + " · Lección " + leccion.getNumeroLeccion()
                + " · " + hora(leccion.getHoraInicio()) + " – " + hora(leccion.getHoraFin());
    }

    private static String hora(LocalTime hora) {
        return hora == null ? "--:--" : HORA.format(hora);
    }

    private static String unir(Set<String> valores) {
        String texto = valores.stream().filter(valor -> valor != null && !valor.isBlank())
                .collect(Collectors.joining(", "));
        return texto.isBlank() ? "—" : texto;
    }

    private static int indice(String dia, List<String> dias) {
        int posicion = dias.indexOf(dia);
        return posicion < 0 ? Integer.MAX_VALUE : posicion;
    }

    private static String dia(LocalDate fecha) {
        if (fecha == null) {
            return null;
        }
        return switch (fecha.getDayOfWeek()) {
            case MONDAY -> "LUNES";
            case TUESDAY -> "MARTES";
            case WEDNESDAY -> "MIERCOLES";
            case THURSDAY -> "JUEVES";
            case FRIDAY -> "VIERNES";
            case SATURDAY -> "SABADO";
            default -> null;
        };
    }

    private static <T> Long elegir(List<T> opciones, Long id, Function<T, Long> identificador) {
        if (opciones.isEmpty()) {
            return null;
        }
        if (id != null && opciones.stream().anyMatch(opcion -> id.equals(identificador.apply(opcion)))) {
            return id;
        }
        return identificador.apply(opciones.get(0));
    }

    private static final class OpcionBuilder {
        private final String clave;
        private final Long materiaId;
        private final Long leccionId;
        private final String nombre;
        private final String docenteNombre;
        private final String color;
        private final Set<String> aulas = new LinkedHashSet<>();
        private final Set<String> docentes = new LinkedHashSet<>();

        private OpcionBuilder(HorarioLeccion leccion, String clave) {
            this.clave = clave;
            this.materiaId = leccion.getMateria().getId();
            this.leccionId = leccion.getId();
            this.nombre = leccion.getMateria().getNombre();
            this.docenteNombre = leccion.getDocente() != null && leccion.getDocente().getNombre() != null
                    ? leccion.getDocente().getNombre()
                    : "";
            String colorMateria = leccion.getMateria().getColor();
            this.color = colorMateria != null && colorMateria.matches("^#[0-9a-fA-F]{6}$") ? colorMateria : "#2d5a87";
        }
    }
}
