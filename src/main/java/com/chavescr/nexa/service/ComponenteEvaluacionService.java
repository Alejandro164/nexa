package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.NombresRubros;
import com.chavescr.nexa.entity.ComponenteEvaluacion;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.repository.ComponenteEvaluacionRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MateriaRepository;

/**
 * Componentes de evaluación de cada dirección. Una dirección sin componentes recibe "General" y los casos más
 * comunes de los artículos 40 y 41 del Reglamento de Evaluación de los Aprendizajes; después el director los
 * administra libremente. Las notas leen los porcentajes de aquí a través de la materia.
 */
@Service
@Transactional
public class ComponenteEvaluacionService {

    public static final String NOMBRE_GENERAL = "General";

    private static final int LARGO_NOMBRE_RUBRO = 60;
    private static final int LARGO_EMOJI = 16;

    private static final List<Predeterminado> PREDETERMINADOS = List.of(
            new Predeterminado(NOMBRE_GENERAL, "Reparto por defecto de Nexa", 40, 15, 20, 20, 5),
            new Predeterminado("I y II Ciclo — Básicas",
                    "Art. 40 a) · Matemática, Estudios Sociales y Cívica, Ciencias, Español, Lengua Extranjera",
                    50, 10, 0, 35, 5),
            new Predeterminado("I y II Ciclo — Complementarias",
                    "Art. 40 b) · Ed. Musical, Ed. Física, Ed. para el Hogar, Artes Industriales",
                    60, 10, 0, 25, 5),
            new Predeterminado("III Ciclo — Básicas",
                    "Art. 41 a) · Matemática, Español, Estudios Sociales, Ciencias, Lengua Extranjera",
                    45, 10, 0, 40, 5),
            new Predeterminado("III Ciclo — Complementarias",
                    "Art. 41 b) · Cívica, Artes Plásticas, Ed. para el Hogar, Artes Industriales, Ed. Física, "
                            + "Ed. Musical, Psicología",
                    45, 10, 40, 0, 5),
            new Predeterminado("III Ciclo — Valor agregado", "Art. 41 c)", 35, 10, 20, 30, 5),
            new Predeterminado("Educación Religiosa", "Art. 40 c) y 41 e)", 70, 25, 0, 0, 5));

    private final ComponenteEvaluacionRepository repository;
    private final DireccionRepository direccionRepository;
    private final MateriaRepository materiaRepository;

    public ComponenteEvaluacionService(ComponenteEvaluacionRepository repository,
            DireccionRepository direccionRepository, MateriaRepository materiaRepository) {
        this.repository = repository;
        this.direccionRepository = direccionRepository;
        this.materiaRepository = materiaRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<ComponenteEvaluacion> listar(Long direccionId) {
        asegurarPredeterminados(direccionId);
        return repository.findByDireccionIdOrderByOrdenAscNombreAsc(direccionId);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<ComponenteEvaluacion> listarActivos(Long direccionId) {
        asegurarPredeterminados(direccionId);
        return repository.findByDireccionIdAndActivoTrueOrderByOrdenAscNombreAsc(direccionId);
    }

    /** Cantidad de materias por id de componente; los componentes sin materias no aparecen. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, Long> contarMaterias(Long direccionId) {
        Map<Long, Long> conteo = new HashMap<>();
        for (Object[] fila : materiaRepository.contarPorComponente(direccionId)) {
            conteo.put((Long) fila[0], (Long) fila[1]);
        }
        return conteo;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ComponenteEvaluacion obtener(Long direccionId, Long id) {
        return repository.findByIdAndDireccionId(id, direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Componente no encontrado"));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public ComponenteEvaluacion obtenerActivo(Long direccionId, Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Debe seleccionar un componente de evaluación");
        }
        return repository.findByIdAndDireccionId(id, direccionId)
                .filter(componente -> Boolean.TRUE.equals(componente.getActivo()))
                .orElseThrow(() -> new IllegalArgumentException("Componente de evaluación no encontrado"));
    }

    /** Crea el componente si {@code datos.id} es null; si no, lo actualiza. */
    @Transactional(rollbackFor = Exception.class)
    public ComponenteEvaluacion guardar(Long direccionId, ComponenteEvaluacion datos) {
        String nombre = normalizarNombre(datos.getNombre());
        boolean repetido = datos.getId() == null
                ? repository.existsByDireccionIdAndNombreIgnoreCase(direccionId, nombre)
                : repository.existsByDireccionIdAndNombreIgnoreCaseAndIdNot(direccionId, nombre, datos.getId());
        if (repetido) {
            throw new IllegalArgumentException("Ya existe un componente con ese nombre");
        }
        String nombreComponente2 = nombreRubro(datos.getNombreComponente2(), NombresRubros.COTIDIANO);
        String nombreComponente3 = nombreRubro(datos.getNombreComponente3(), NombresRubros.TAREAS);
        String nombreComponente4 = nombreRubro(datos.getNombreComponente4(), NombresRubros.PROYECTO);
        String nombreComponente5 = nombreRubro(datos.getNombreComponente5(), NombresRubros.PRUEBAS);
        NombresRubros nombres = new NombresRubros(nombreComponente2, nombreComponente3, nombreComponente4,
                nombreComponente5, null);
        String emojiComponente2 = emojiRubro(datos.getEmojiComponente2(), NombresRubros.EMOJI_COTIDIANO,
                nombres.getCotidiano());
        String emojiComponente3 = emojiRubro(datos.getEmojiComponente3(), NombresRubros.EMOJI_TAREAS, nombres.getTareas());
        String emojiComponente4 = emojiRubro(datos.getEmojiComponente4(), NombresRubros.EMOJI_PROYECTO,
                nombres.getProyecto());
        String emojiComponente5 = emojiRubro(datos.getEmojiComponente5(), NombresRubros.EMOJI_PRUEBAS, nombres.getPruebas());
        String emojiAsistencia = emojiRubro(datos.getEmojiAsistencia(), NombresRubros.EMOJI_ASISTENCIA,
                nombres.getAsistencia());

        int componente2 = porcentaje(datos.getComponente2(), nombres.getCotidiano());
        int componente3 = porcentaje(datos.getComponente3(), nombres.getTareas());
        int componente4 = porcentaje(datos.getComponente4(), nombres.getProyecto());
        int componente5 = porcentaje(datos.getComponente5(), nombres.getPruebas());
        int componente6 = porcentaje(datos.getComponente6(), "rubro");
        int componente7 = porcentaje(datos.getComponente7(), "rubro");
        int asistencia = porcentaje(datos.getAsistencia(), nombres.getAsistencia());
        if (componente2 + componente3 + componente4 + componente5 + componente6 + componente7 == 0) {
            throw new IllegalArgumentException("Agrega al menos un rubro además de la asistencia");
        }
        int total = componente2 + componente3 + componente4 + componente5 + componente6 + componente7 + asistencia;
        if (total != 100) {
            throw new IllegalArgumentException(
                    "La suma de los porcentajes debe ser exactamente 100% (actual: " + total + "%)");
        }
        String nombreComponente6 = componente6 > 0 ? nombreDefinido(datos.getNombreComponente6()) : null;
        String nombreComponente7 = componente7 > 0 ? nombreDefinido(datos.getNombreComponente7()) : null;
        String emojiComponente6 = componente6 > 0
                ? emojiRubro(datos.getEmojiComponente6(), "📌", nombreComponente6) : null;
        String emojiComponente7 = componente7 > 0
                ? emojiRubro(datos.getEmojiComponente7(), "📌", nombreComponente7) : null;
        validarNombresActivos(componente2, nombreComponente2, nombres.getCotidiano(), componente3, nombreComponente3,
                nombres.getTareas(), componente4, nombreComponente4, nombres.getProyecto(), componente5, nombreComponente5,
                nombres.getPruebas(), nombres.getAsistencia(), componente6, nombreComponente6, componente7,
                nombreComponente7);

        ComponenteEvaluacion componente;
        if (datos.getId() == null) {
            componente = new ComponenteEvaluacion();
            componente.setDireccion(direccion(direccionId));
            componente.setOrden(siguienteOrden(direccionId));
        } else {
            componente = obtener(direccionId, datos.getId());
        }
        componente.setNombre(nombre);
        componente.setDescripcion(normalizarDescripcion(datos.getDescripcion()));
        componente.setComponente2(componente2);
        componente.setComponente3(componente3);
        componente.setComponente4(componente4);
        componente.setComponente5(componente5);
        componente.setAsistencia(asistencia);
        componente.setComponente6(componente6);
        componente.setComponente7(componente7);
        componente.setNombreComponente2(nombreComponente2);
        componente.setNombreComponente3(nombreComponente3);
        componente.setNombreComponente4(nombreComponente4);
        componente.setNombreComponente5(nombreComponente5);
        componente.setNombreComponente6(nombreComponente6);
        componente.setNombreComponente7(nombreComponente7);
        componente.setEmojiComponente2(emojiComponente2);
        componente.setEmojiComponente3(emojiComponente3);
        componente.setEmojiComponente4(emojiComponente4);
        componente.setEmojiComponente5(emojiComponente5);
        componente.setEmojiAsistencia(emojiAsistencia);
        componente.setEmojiComponente6(emojiComponente6);
        componente.setEmojiComponente7(emojiComponente7);
        componente.setActivo(datos.getActivo() == null || datos.getActivo());
        return repository.save(componente);
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminar(Long direccionId, Long id) {
        ComponenteEvaluacion componente = obtener(direccionId, id);
        if (materiaRepository.existsByComponenteEvaluacionId(id)) {
            throw new IllegalArgumentException(
                    "Este componente tiene materias asignadas; cámbialas de componente o desactívalo");
        }
        repository.delete(componente);
    }

    /** Nombres de los rubros según el componente de la materia; sin componente, los predeterminados. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public NombresRubros nombresDeMateria(Long direccionId, Long materiaId) {
        if (materiaId == null) {
            return NombresRubros.PREDETERMINADOS;
        }
        return materiaRepository.findByIdAndDireccionId(materiaId, direccionId)
                .map(Materia::getComponenteEvaluacion)
                .map(ComponenteEvaluacion::getNombresRubros)
                .orElse(NombresRubros.PREDETERMINADOS);
    }

    /** Nombres de los rubros de cada materia de la dirección que tiene componente, por id de materia. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, NombresRubros> nombresPorMateria(Long direccionId) {
        Map<Long, NombresRubros> nombres = new HashMap<>();
        for (Materia materia : materiaRepository.findByDireccionIdOrderByNombreAsc(direccionId)) {
            if (materia.getComponenteEvaluacion() != null) {
                nombres.put(materia.getId(), materia.getComponenteEvaluacion().getNombresRubros());
            }
        }
        return nombres;
    }

    /** Pesos de la materia (cotidiano, tareas, proyecto, pruebas, asistencia). */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public int[] pesosDeMateria(Long direccionId, Long materiaId) {
        return materiaRepository.findByIdAndDireccionId(materiaId, direccionId)
                .map(Materia::getComponenteEvaluacion)
                .map(ComponenteEvaluacion::pesos)
                .orElseGet(() -> ComponenteEvaluacion.PESOS_POR_DEFECTO.clone());
    }

    /** Pesos de cada materia de la dirección, por id de materia. */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Map<Long, int[]> pesosPorMateria(Long direccionId) {
        Map<Long, int[]> pesos = new HashMap<>();
        for (Materia materia : materiaRepository.findByDireccionIdOrderByNombreAsc(direccionId)) {
            if (materia.getComponenteEvaluacion() != null) {
                pesos.put(materia.getId(), materia.getComponenteEvaluacion().pesos());
            }
        }
        return pesos;
    }

    /**
     * Asegura los componentes de la dirección y asigna uno a las materias que no tienen. Usa "General" o, si
     * el director lo renombró o eliminó, el primero de la lista. Devuelve cuántas materias se asignaron.
     */
    @Transactional(rollbackFor = Exception.class)
    public int asignarAMateriasSinComponente(Long direccionId) {
        asegurarPredeterminados(direccionId);
        return repository.findFirstByDireccionIdAndNombreIgnoreCase(direccionId, NOMBRE_GENERAL)
                .or(() -> repository.findFirstByDireccionIdOrderByOrdenAscNombreAsc(direccionId))
                .map(componente -> materiaRepository.asignarComponenteFaltante(direccionId, componente))
                .orElse(0);
    }

    /** Solo siembra cuando la dirección no tiene ningún componente, para no revivir los que el director borró. */
    private void asegurarPredeterminados(Long direccionId) {
        if (repository.existsByDireccionId(direccionId)) {
            return;
        }
        Direccion direccion = direccion(direccionId);
        int orden = 1;
        for (Predeterminado predeterminado : PREDETERMINADOS) {
            ComponenteEvaluacion componente = new ComponenteEvaluacion();
            componente.setDireccion(direccion);
            componente.setNombre(predeterminado.nombre());
            componente.setDescripcion(predeterminado.descripcion());
            componente.setComponente2(predeterminado.cotidiano());
            componente.setComponente3(predeterminado.tareas());
            componente.setComponente4(predeterminado.proyecto());
            componente.setComponente5(predeterminado.pruebas());
            componente.setAsistencia(predeterminado.asistencia());
            componente.setOrden(orden++);
            componente.setActivo(true);
            try {
                repository.saveAndFlush(componente);
            } catch (DataIntegrityViolationException ignored) {
                // Otro request ya creó el predeterminado.
            }
        }
    }

    private Direccion direccion(Long direccionId) {
        return direccionRepository.findById(direccionId)
                .orElseThrow(() -> new IllegalArgumentException("Dirección no encontrada"));
    }

    private int siguienteOrden(Long direccionId) {
        return repository.findByDireccionIdOrderByOrdenAscNombreAsc(direccionId).stream()
                .map(ComponenteEvaluacion::getOrden)
                .filter(orden -> orden != null)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0) + 1;
    }

    /**
     * Nombre propio de un rubro: se guarda null si viene vacío o igual al predeterminado, para que el
     * componente siga usando el nombre estándar.
     */
    private static String nombreRubro(String nombre, String predeterminado) {
        String limpio = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (limpio.isEmpty() || limpio.equals(predeterminado)) {
            return null;
        }
        if (limpio.length() > LARGO_NOMBRE_RUBRO) {
            throw new IllegalArgumentException("El nombre del rubro «" + predeterminado + "» admite hasta "
                    + LARGO_NOMBRE_RUBRO + " caracteres");
        }
        return limpio;
    }

    /**
     * Emoji propio de un rubro: null si viene vacío o igual al predeterminado (sigue el de la institución). Solo
     * acepta emojis: nada de letras, números ni etiquetas, y a lo sumo {@value #LARGO_EMOJI} caracteres (algunos
     * emojis ocupan varios, como ✏️ o 👨‍🏫).
     */
    private static String emojiRubro(String emoji, String predeterminado, String rubro) {
        String limpio = emoji == null ? "" : emoji.strip();
        if (limpio.isEmpty() || limpio.equals(predeterminado)) {
            return null;
        }
        if (limpio.length() > LARGO_EMOJI || limpio.codePoints().anyMatch(c -> Character.isLetterOrDigit(c)
                || Character.isWhitespace(c) || c == '<' || c == '>' || c == '&' || c == '"' || c == '\'')) {
            throw new IllegalArgumentException("El emoji del rubro «" + rubro + "» no es válido");
        }
        return limpio;
    }

    /** Nombre que escribió el usuario en los cupos 5 y 6. No hay nombre predeterminado. */
    private static String nombreDefinido(String nombre) {
        String limpio = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (limpio.isEmpty()) {
            throw new IllegalArgumentException("Indica el nombre de cada rubro");
        }
        if (limpio.length() > LARGO_NOMBRE_RUBRO) {
            throw new IllegalArgumentException("El nombre del rubro admite hasta " + LARGO_NOMBRE_RUBRO + " caracteres");
        }
        return limpio;
    }

    /**
     * Compara los rubros que de verdad están: un cupo en 0% sin nombre propio no ocupa su nombre
     * predeterminado. La asistencia siempre entra, porque es el cupo 1 y conserva el nombre.
     */
    private static void validarNombresActivos(int cotidiano, String nombreCotidiano, String visibleCotidiano,
            int tareas, String nombreTareas, String visibleTareas, int proyecto, String nombreProyecto,
            String visibleProyecto, int pruebas, String nombrePruebas, String visiblePruebas,
            String visibleAsistencia, int componente5, String nombreComponente5, int componente6,
            String nombreComponente6) {
        List<String> visibles = new ArrayList<>();
        if (cotidiano > 0 || nombreCotidiano != null) {
            visibles.add(visibleCotidiano);
        }
        if (tareas > 0 || nombreTareas != null) {
            visibles.add(visibleTareas);
        }
        if (proyecto > 0 || nombreProyecto != null) {
            visibles.add(visibleProyecto);
        }
        if (pruebas > 0 || nombrePruebas != null) {
            visibles.add(visiblePruebas);
        }
        visibles.add(visibleAsistencia);
        if (componente5 > 0 && nombreComponente5 != null) {
            visibles.add(nombreComponente5);
        }
        if (componente6 > 0 && nombreComponente6 != null) {
            visibles.add(nombreComponente6);
        }
        Set<String> usados = new HashSet<>();
        for (String nombre : visibles) {
            if (!usados.add(nombre.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Dos rubros del componente no pueden llamarse «" + nombre + "»");
            }
        }
    }

    private int porcentaje(Integer valor, String rubro) {
        int numero = valor == null ? 0 : valor;
        if (numero < 0 || numero > 100) {
            throw new IllegalArgumentException("El porcentaje de " + rubro + " debe estar entre 0 y 100");
        }
        return numero;
    }

    private String normalizarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("Indica el nombre del componente");
        }
        String limpio = nombre.trim().replaceAll("\\s+", " ");
        if (limpio.length() > 60) {
            throw new IllegalArgumentException("El nombre no puede superar 60 caracteres");
        }
        return limpio;
    }

    private String normalizarDescripcion(String descripcion) {
        if (descripcion == null || descripcion.isBlank()) {
            return null;
        }
        String limpia = descripcion.trim().replaceAll("\\s+", " ");
        if (limpia.length() > 160) {
            throw new IllegalArgumentException("La descripción no puede superar 160 caracteres");
        }
        return limpia;
    }

    private record Predeterminado(String nombre, String descripcion, int cotidiano, int tareas, int proyecto,
            int pruebas, int asistencia) {
    }
}
