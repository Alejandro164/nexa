package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.FilaPermisoAsistente;
import com.chavescr.nexa.dto.VistaPermisosAsistente;
import com.chavescr.nexa.entity.AsistentePermisoRol;
import com.chavescr.nexa.repository.AsistentePermisoRolRepository;

/**
 * Permisos configurables del Chat de Inicio: qué herramientas puede usar cada rol.
 *
 * <p>La matriz vive en {@code asistente_permiso_rol} y la edita solo {@code ROLE_SYSTEM_CONFIG}
 * (la ruta {@code /configuracion/**} ya lo exige en {@code SecurityConfig}). Es global, no por
 * dirección, porque el chat tampoco distingue direcciones en sus permisos por rol: la dirección en
 * sesión y la visibilidad de cada fila las siguen aplicando los servicios de dominio.
 *
 * <p>Resolución, fail-closed: una herramienta se ofrece solo si algún rol real del usuario la tiene
 * permitida (unión, igual que los grupos {@code esGestion}/{@code esStaffEscolar}/{@code veEscolar}
 * que esto reemplaza). Si una combinación rol-herramienta no tiene fila guardada, vale el permiso
 * por defecto de la herramienta ({@code HerramientaAsistente.disponiblePara} evaluado para ese rol
 * solo). Esos valores por defecto reproducen exactamente el acceso anterior a esta configuración,
 * así que una base sin sembrar se comporta igual que antes.
 *
 * <p>Este servicio no conoce las herramientas: quien lo llama le pasa las registradas
 * ({@link AsistenteRegistro}), para no crear una dependencia circular. El catálogo de abajo solo
 * aporta el texto y el grupo con que la pantalla presenta cada herramienta; el permiso por defecto
 * nunca se duplica aquí, sale siempre de la herramienta.
 */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class AsistentePermisoService {

    private static final Logger log = LoggerFactory.getLogger(AsistentePermisoService.class);

    /** Columnas de la matriz, en el orden de la pantalla. */
    public static final List<VistaPermisosAsistente.RolPermisoAsistente> ROLES = List.of(
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_ADMIN", "Administrador"),
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_DIRECTOR", "Director"),
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_DOCENTE", "Docente"),
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_PADRE", "Padre de familia"),
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_ESTUDIANTE", "Estudiante"),
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_SYSTEM_CONFIG", "System Config"));

    private static final Set<String> ROLES_CONOCIDOS = ROLES.stream()
            .map(VistaPermisosAsistente.RolPermisoAsistente::rol)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /** Texto de pantalla de cada herramienta: etiqueta, grupo y si expone datos personales. */
    private record Presentacion(String etiqueta, String grupo, boolean sensible) {
    }

    private static final String GRUPO_INICIO = "Inicio";
    private static final String GRUPO_ESTUDIANTES = "Estudiantes y notas";
    private static final String GRUPO_HORARIO = "Horario y Classroom";
    private static final String GRUPO_GESTION = "Gestión académica";
    private static final String GRUPO_AGENDA = "Agenda y comunicación";
    private static final String GRUPO_DIRECCION = "Administración de la dirección";
    private static final String GRUPO_ARCHIVOS = "Archivos y avisos";
    private static final String GRUPO_PLATAFORMA = "Plataforma";
    private static final String GRUPO_OTRAS = "Otras consultas";

    private static final List<String> GRUPOS = List.of(GRUPO_INICIO, GRUPO_ESTUDIANTES, GRUPO_HORARIO,
            GRUPO_GESTION, GRUPO_AGENDA, GRUPO_DIRECCION, GRUPO_ARCHIVOS, GRUPO_PLATAFORMA, GRUPO_OTRAS);

    private static final Map<String, Presentacion> CATALOGO = catalogo();

    private static Map<String, Presentacion> catalogo() {
        Map<String, Presentacion> c = new LinkedHashMap<>();
        c.put("resumen_de_hoy", new Presentacion("Resumen de hoy (panel de Inicio)", GRUPO_INICIO, false));
        c.put("rendimiento_del_periodo", new Presentacion("Rendimiento de la dirección", GRUPO_INICIO, true));
        c.put("buscar_estudiantes", new Presentacion("Buscar estudiantes", GRUPO_ESTUDIANTES, true));
        c.put("resumen_de_estudiante", new Presentacion("Ficha y resumen de un estudiante", GRUPO_ESTUDIANTES, true));
        c.put("desglose_de_notas", new Presentacion("Desglose de notas por componente", GRUPO_ESTUDIANTES, true));
        c.put("detalle_de_materia", new Presentacion("Detalle de rubros de una materia", GRUPO_ESTUDIANTES, true));
        c.put("ausencias_del_periodo", new Presentacion("Ausencias y tardías del período", GRUPO_ESTUDIANTES, true));
        c.put("llamadas_de_atencion", new Presentacion("Llamadas de atención", GRUPO_ESTUDIANTES, true));
        c.put("boletas_del_estudiante", new Presentacion("Boletas del estudiante", GRUPO_ESTUDIANTES, true));
        c.put("detalle_de_conducta", new Presentacion("Detalle de conducta (desde Notas)", GRUPO_ESTUDIANTES, true));
        c.put("nota_de_conducta", new Presentacion("Nota de conducta", GRUPO_ESTUDIANTES, true));
        c.put("incidentes_de_conducta", new Presentacion("Incidentes de conducta", GRUPO_ESTUDIANTES, true));
        c.put("horario_de_la_semana", new Presentacion("Horario de la semana", GRUPO_HORARIO, false));
        c.put("lecciones_del_dia", new Presentacion("Lecciones de un día", GRUPO_HORARIO, false));
        c.put("clases_de_classroom", new Presentacion("Clases de Classroom", GRUPO_HORARIO, false));
        c.put("publicaciones_de_clase", new Presentacion("Publicaciones de una clase", GRUPO_HORARIO, false));
        c.put("carga_academica", new Presentacion("Carga académica", GRUPO_GESTION, false));
        c.put("promedio_de_materia", new Presentacion("Promedio de una materia y sección", GRUPO_GESTION, true));
        c.put("historial_de_cambios", new Presentacion("Historial de cambios de notas", GRUPO_GESTION, true));
        c.put("subgrupos", new Presentacion("Subgrupos y materias especiales", GRUPO_GESTION, false));
        c.put("asistencia_de_estudiante", new Presentacion("Asistencia de un estudiante", GRUPO_GESTION, true));
        c.put("estructura_academica", new Presentacion("Estructura académica", GRUPO_GESTION, false));
        c.put("docentes_y_asignaciones", new Presentacion("Docentes y asignaciones", GRUPO_GESTION, false));
        c.put("entregas_academicas", new Presentacion("Entregas académicas", GRUPO_GESTION, false));
        c.put("agenda", new Presentacion("Agenda y calendario MEP", GRUPO_AGENDA, false));
        c.put("planes_de_trabajo", new Presentacion("Planes de trabajo", GRUPO_AGENDA, false));
        c.put("recordatorios", new Presentacion("Recordatorios propios", GRUPO_AGENDA, false));
        c.put("mensajes", new Presentacion("Mensajes", GRUPO_AGENDA, true));
        c.put("comunicados", new Presentacion("Comunicados", GRUPO_AGENDA, false));
        c.put("oficios", new Presentacion("Oficios", GRUPO_DIRECCION, false));
        c.put("personal", new Presentacion("Personal (estudiantes, docentes, acción)", GRUPO_DIRECCION, true));
        c.put("contacto", new Presentacion("Directorio de Contacto", GRUPO_DIRECCION, true));
        c.put("contactos_externos", new Presentacion("Contactos externos", GRUPO_DIRECCION, true));
        c.put("regimen_disciplinario", new Presentacion("Régimen disciplinario", GRUPO_DIRECCION, true));
        c.put("solicitudes", new Presentacion("Solicitudes", GRUPO_DIRECCION, true));
        c.put("visitas", new Presentacion("Visitas (control de acceso)", GRUPO_DIRECCION, true));
        c.put("retiros_del_dia", new Presentacion("Retiros del día", GRUPO_DIRECCION, true));
        c.put("matriculas", new Presentacion("Matrículas", GRUPO_DIRECCION, true));
        c.put("asistencia_del_personal", new Presentacion("Asistencia del personal", GRUPO_DIRECCION, true));
        c.put("envio_de_notas_pendientes", new Presentacion("Envío de notas pendientes", GRUPO_DIRECCION, false));
        c.put("bitacora_direccion", new Presentacion("Bitácora de la dirección", GRUPO_DIRECCION, true));
        c.put("nube_nexa", new Presentacion("Nube Nexa (nombre y fecha)", GRUPO_ARCHIVOS, false));
        c.put("mis_notificaciones", new Presentacion("Notificaciones propias", GRUPO_ARCHIVOS, false));
        c.put("instituciones_y_direcciones", new Presentacion("Instituciones y direcciones", GRUPO_PLATAFORMA, false));
        c.put("accesos_recientes", new Presentacion("Accesos recientes", GRUPO_PLATAFORMA, true));
        return Map.copyOf(c);
    }

    private final AsistentePermisoRolRepository repository;

    public AsistentePermisoService(AsistentePermisoRolRepository repository) {
        this.repository = repository;
    }

    /**
     * Nombres de herramientas que este usuario puede usar entre las registradas. Es la única
     * resolución de permisos del chat: la usa {@link AsistenteRegistro} al ofrecer las herramientas
     * y de nuevo al ejecutar cada una, para que forzar el nombre de una herramienta no otorgada no
     * devuelva datos.
     */
    public Set<String> permitidas(ContextoAsistente ctx, Collection<HerramientaAsistente> herramientas) {
        Set<String> resultado = new LinkedHashSet<>();
        if (ctx == null || ctx.roles() == null || ctx.roles().isEmpty() || herramientas == null) {
            return resultado;
        }
        Map<String, Boolean> guardados = mapaGuardado();
        for (HerramientaAsistente herramienta : herramientas) {
            if (permitido(ctx, herramienta, guardados)) {
                resultado.add(herramienta.nombre());
            }
        }
        return resultado;
    }

    /** Matriz completa para la pantalla, agrupada y con el valor efectivo (guardado o por defecto). */
    public VistaPermisosAsistente matriz(Collection<HerramientaAsistente> herramientas) {
        Map<String, Boolean> guardados = mapaGuardado();
        List<FilaPermisoAsistente> filas = new ArrayList<>();
        for (HerramientaAsistente herramienta : ordenadasPorGrupo(herramientas)) {
            Map<String, Boolean> porRol = new LinkedHashMap<>();
            for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
                porRol.put(rol.rol(), valor(rol.rol(), herramienta, guardados));
            }
            Presentacion presentacion = presentacionDe(herramienta.nombre());
            filas.add(new FilaPermisoAsistente(herramienta.nombre(), presentacion.etiqueta(),
                    presentacion.grupo(), presentacion.sensible(), Map.copyOf(porRol)));
        }
        return new VistaPermisosAsistente(ROLES, List.copyOf(filas), GRUPOS);
    }

    /**
     * Guarda la matriz completa: cada combinación conocida de rol y herramienta queda con un valor
     * explícito (las casillas no marcadas llegan como conjunto vacío y se guardan en falso). Un rol
     * o una herramienta desconocidos rechazan todo el guardado, para no persistir permisos sobre
     * nombres que el chat ya no registra.
     */
    @Transactional(rollbackFor = Exception.class)
    public void guardar(Map<String, Set<String>> marcadasPorRol, Collection<HerramientaAsistente> herramientas) {
        Set<String> conocidas = nombresConocidos(herramientas);
        Map<String, Set<String>> marcadas = marcadasPorRol == null ? Map.of() : marcadasPorRol;
        for (Map.Entry<String, Set<String>> entrada : marcadas.entrySet()) {
            if (!ROLES_CONOCIDOS.contains(entrada.getKey())) {
                throw new IllegalArgumentException("Rol no reconocido: " + entrada.getKey());
            }
            for (String herramienta : entrada.getValue()) {
                if (!conocidas.contains(herramienta)) {
                    throw new IllegalArgumentException("La herramienta " + herramienta + " ya no existe en el chat.");
                }
            }
        }
        Map<String, AsistentePermisoRol> existentes = new LinkedHashMap<>();
        for (AsistentePermisoRol fila : repository.findAllByOrderByHerramientaAscRolAsc()) {
            existentes.put(clave(fila.getRol(), fila.getHerramienta()), fila);
        }
        for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
            Set<String> permitidas = marcadas.getOrDefault(rol.rol(), Set.of());
            for (HerramientaAsistente herramienta : herramientas) {
                AsistentePermisoRol fila = existentes.computeIfAbsent(clave(rol.rol(), herramienta.nombre()),
                        k -> nuevaFila(rol.rol(), herramienta.nombre()));
                fila.setPermitido(permitidas.contains(herramienta.nombre()));
                repository.save(fila);
            }
        }
    }

    /** Vuelve a escribir, de forma explícita, los permisos por defecto de cada herramienta. */
    @Transactional(rollbackFor = Exception.class)
    public void restablecer(Collection<HerramientaAsistente> herramientas) {
        Map<String, Set<String>> porDefecto = new LinkedHashMap<>();
        for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
            Set<String> nombres = new LinkedHashSet<>();
            for (HerramientaAsistente herramienta : herramientas) {
                if (porDefecto(herramienta, rol.rol())) {
                    nombres.add(herramienta.nombre());
                }
            }
            porDefecto.put(rol.rol(), nombres);
        }
        guardar(porDefecto, herramientas);
    }

    private boolean permitido(ContextoAsistente ctx, HerramientaAsistente herramienta,
            Map<String, Boolean> guardados) {
        for (String rol : ctx.roles()) {
            if (ROLES_CONOCIDOS.contains(rol) && valor(rol, herramienta, guardados)) {
                return true;
            }
        }
        return false;
    }

    /** Valor efectivo de una combinación: el guardado si existe; si no, el por defecto del rol. */
    private boolean valor(String rol, HerramientaAsistente herramienta, Map<String, Boolean> guardados) {
        Boolean guardado = guardados.get(clave(rol, herramienta.nombre()));
        return guardado != null ? guardado : porDefecto(herramienta, rol);
    }

    /**
     * Permiso por defecto de un rol solo, derivado del predicado de la herramienta. Evaluar el
     * predicado con un contexto de un único rol garantiza que la matriz inicial es, rol a rol, la
     * misma que el chat aplicaba cuando el acceso estaba escrito en el código.
     */
    static boolean porDefecto(HerramientaAsistente herramienta, String rol) {
        ContextoAsistente soloEseRol = new ContextoAsistente(1L, "", 1L, "", Set.of(rol));
        return herramienta.disponiblePara(soloEseRol);
    }

    private Map<String, Boolean> mapaGuardado() {
        Map<String, Boolean> guardados = new LinkedHashMap<>();
        for (AsistentePermisoRol fila : repository.findAllByOrderByHerramientaAscRolAsc()) {
            guardados.put(clave(fila.getRol(), fila.getHerramienta()), fila.isPermitido());
        }
        return guardados;
    }

    private List<HerramientaAsistente> ordenadasPorGrupo(Collection<HerramientaAsistente> herramientas) {
        List<HerramientaAsistente> ordenadas = new ArrayList<>(herramientas);
        ordenadas.sort((a, b) -> {
            int grupo = Integer.compare(GRUPOS.indexOf(presentacionDe(a.nombre()).grupo()),
                    GRUPOS.indexOf(presentacionDe(b.nombre()).grupo()));
            return grupo != 0 ? grupo : a.nombre().compareTo(b.nombre());
        });
        return ordenadas;
    }

    private Presentacion presentacionDe(String nombre) {
        Presentacion presentacion = CATALOGO.get(nombre);
        if (presentacion == null) {
            log.warn("El chat registró la herramienta {} sin presentación en el catálogo de permisos", nombre);
            return new Presentacion(nombre, GRUPO_OTRAS, true);
        }
        return presentacion;
    }

    private static Set<String> nombresConocidos(Collection<HerramientaAsistente> herramientas) {
        Set<String> nombres = new LinkedHashSet<>();
        for (HerramientaAsistente herramienta : herramientas) {
            nombres.add(herramienta.nombre());
        }
        return nombres;
    }

    private static AsistentePermisoRol nuevaFila(String rol, String herramienta) {
        AsistentePermisoRol fila = new AsistentePermisoRol();
        fila.setRol(rol);
        fila.setHerramienta(herramienta);
        return fila;
    }

    private static String clave(String rol, String herramienta) {
        return rol + "|" + herramienta;
    }
}
