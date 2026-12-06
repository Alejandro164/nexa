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
            new VistaPermisosAsistente.RolPermisoAsistente("ROLE_PADRE", "Padre"),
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
        c.put("resumen_de_hoy", new Presentacion("Resumen de hoy", GRUPO_INICIO, false));
        c.put("rendimiento_del_periodo", new Presentacion("Rendimiento de la dirección", GRUPO_INICIO, true));
        c.put("buscar_estudiantes", new Presentacion("Buscar estudiantes", GRUPO_ESTUDIANTES, true));
        c.put("resumen_de_estudiante", new Presentacion("Ficha de estudiante", GRUPO_ESTUDIANTES, true));
        c.put("desglose_de_notas", new Presentacion("Desglose de notas", GRUPO_ESTUDIANTES, true));
        c.put("detalle_de_materia", new Presentacion("Detalle de rubros", GRUPO_ESTUDIANTES, true));
        c.put("ausencias_del_periodo", new Presentacion("Ausencias y tardías", GRUPO_ESTUDIANTES, true));
        c.put("llamadas_de_atencion", new Presentacion("Llamadas de atención", GRUPO_ESTUDIANTES, true));
        c.put("boletas_del_estudiante", new Presentacion("Boletas del estudiante", GRUPO_ESTUDIANTES, true));
        c.put("detalle_de_conducta", new Presentacion("Detalle de conducta", GRUPO_ESTUDIANTES, true));
        c.put("nota_de_conducta", new Presentacion("Nota de conducta", GRUPO_ESTUDIANTES, true));
        c.put("incidentes_de_conducta", new Presentacion("Incidentes de conducta", GRUPO_ESTUDIANTES, true));
        c.put("horario_de_la_semana", new Presentacion("Horario semanal", GRUPO_HORARIO, false));
        c.put("lecciones_del_dia", new Presentacion("Lecciones del día", GRUPO_HORARIO, false));
        c.put("clases_de_classroom", new Presentacion("Clases de Classroom", GRUPO_HORARIO, false));
        c.put("publicaciones_de_clase", new Presentacion("Publicaciones de clase", GRUPO_HORARIO, false));
        c.put("carga_academica", new Presentacion("Carga académica", GRUPO_GESTION, false));
        c.put("promedio_de_materia", new Presentacion("Promedio por materia", GRUPO_GESTION, true));
        c.put("historial_de_cambios", new Presentacion("Historial de cambios", GRUPO_GESTION, true));
        c.put("subgrupos", new Presentacion("Subgrupos y especiales", GRUPO_GESTION, false));
        c.put("asistencia_de_estudiante", new Presentacion("Asistencia de estudiante", GRUPO_GESTION, true));
        c.put("estructura_academica", new Presentacion("Estructura académica", GRUPO_GESTION, false));
        c.put("docentes_y_asignaciones", new Presentacion("Docentes y asignaciones", GRUPO_GESTION, false));
        c.put("entregas_academicas", new Presentacion("Entregas académicas", GRUPO_GESTION, false));
        c.put("agenda", new Presentacion("Agenda y calendario", GRUPO_AGENDA, false));
        c.put("planes_de_trabajo", new Presentacion("Planes de trabajo", GRUPO_AGENDA, false));
        c.put("recordatorios", new Presentacion("Recordatorios", GRUPO_AGENDA, false));
        c.put("mensajes", new Presentacion("Mensajes", GRUPO_AGENDA, true));
        c.put("comunicados", new Presentacion("Comunicados", GRUPO_AGENDA, false));
        c.put("oficios", new Presentacion("Oficios", GRUPO_DIRECCION, false));
        c.put("personal", new Presentacion("Personal", GRUPO_DIRECCION, true));
        c.put("contacto", new Presentacion("Directorio de contacto", GRUPO_DIRECCION, true));
        c.put("contactos_externos", new Presentacion("Contactos externos", GRUPO_DIRECCION, true));
        c.put("regimen_disciplinario", new Presentacion("Régimen disciplinario", GRUPO_DIRECCION, true));
        c.put("solicitudes", new Presentacion("Solicitudes", GRUPO_DIRECCION, true));
        c.put("visitas", new Presentacion("Visitas", GRUPO_DIRECCION, true));
        c.put("retiros_del_dia", new Presentacion("Retiros del día", GRUPO_DIRECCION, true));
        c.put("matriculas", new Presentacion("Matrículas", GRUPO_DIRECCION, true));
        c.put("asistencia_del_personal", new Presentacion("Asistencia del personal", GRUPO_DIRECCION, true));
        c.put("envio_de_notas_pendientes", new Presentacion("Envío de notas pendientes", GRUPO_DIRECCION, false));
        c.put("bitacora_direccion", new Presentacion("Bitácora de la dirección", GRUPO_DIRECCION, true));
        c.put("nube_nexa", new Presentacion("Nube Nexa", GRUPO_ARCHIVOS, false));
        c.put("mis_notificaciones", new Presentacion("Notificaciones", GRUPO_ARCHIVOS, false));
        c.put("instituciones_y_direcciones", new Presentacion("Instituciones y sedes", GRUPO_PLATAFORMA, false));
        c.put("accesos_recientes", new Presentacion("Accesos recientes", GRUPO_PLATAFORMA, true));
        return Map.copyOf(c);
    }

    private final AsistentePermisoRolRepository repository;

    public AsistentePermisoService(AsistentePermisoRolRepository repository) {
        this.repository = repository;
    }

    /**
     * Nombres de herramientas que este usuario puede usar entre las registradas.
     *
     * <p>Resolución fail-closed con techo de seguridad: una herramienta solo se permite si al menos
     * un rol real del usuario es elegible según {@code SecurityConfig} ({@link #elegible}) y además
     * la matriz configurable la mantiene activa para ese rol.
     */
    public Set<String> permitidas(ContextoAsistente ctx, Collection<HerramientaAsistente> herramientas) {
        Set<String> resultado = new LinkedHashSet<>();
        if (ctx == null || ctx.roles() == null || ctx.roles().isEmpty() || herramientas == null || herramientas.isEmpty()) {
            return resultado;
        }
        Set<String> rolesValidos = ctx.roles().stream()
                .filter(ROLES_CONOCIDOS::contains)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (rolesValidos.isEmpty()) {
            return resultado;
        }
        Map<String, Boolean> guardados = mapaGuardadoPara(rolesValidos);
        for (HerramientaAsistente herramienta : herramientas) {
            if (permitido(rolesValidos, herramienta, guardados)) {
                resultado.add(herramienta.nombre());
            }
        }
        return resultado;
    }

    /** Matriz completa para la pantalla, agrupada y con el valor efectivo y elegibilidad por rol. */
    public VistaPermisosAsistente matriz(Collection<HerramientaAsistente> herramientas) {
        Map<String, Boolean> guardados = mapaGuardado();
        List<FilaPermisoAsistente> filas = new ArrayList<>();
        Set<String> gruposPresentes = new LinkedHashSet<>();
        for (HerramientaAsistente herramienta : ordenadasPorGrupo(herramientas)) {
            Map<String, Boolean> porRol = new LinkedHashMap<>();
            Map<String, Boolean> elegiblePorRol = new LinkedHashMap<>();
            for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
                boolean puede = elegible(herramienta, rol.rol());
                elegiblePorRol.put(rol.rol(), puede);
                porRol.put(rol.rol(), puede && valor(rol.rol(), herramienta, guardados));
            }
            Presentacion presentacion = presentacionDe(herramienta.nombre());
            gruposPresentes.add(presentacion.grupo());
            filas.add(new FilaPermisoAsistente(herramienta.nombre(), presentacion.etiqueta(),
                    presentacion.grupo(), presentacion.sensible(), Map.copyOf(porRol), Map.copyOf(elegiblePorRol)));
        }
        List<String> gruposVisibles = GRUPOS.stream().filter(gruposPresentes::contains).toList();
        return new VistaPermisosAsistente(ROLES, List.copyOf(filas), gruposVisibles);
    }

    /**
     * Guarda la matriz completa: cada combinación conocida de rol y herramienta queda con un valor
     * explícito. Rechaza roles desconocidos, herramientas inexistentes o intentos de habilitar una
     * consulta por encima del techo de seguridad de ese rol.
     */
    @Transactional(rollbackFor = Exception.class)
    public void guardar(Map<String, Set<String>> marcadasPorRol, Collection<HerramientaAsistente> herramientas) {
        if (herramientas == null) {
            throw new IllegalArgumentException("No hay consultas registradas para guardar.");
        }
        Map<String, HerramientaAsistente> porNombre = new LinkedHashMap<>();
        for (HerramientaAsistente herramienta : herramientas) {
            porNombre.put(herramienta.nombre(), herramienta);
        }
        Map<String, Set<String>> marcadas = marcadasPorRol == null ? Map.of() : marcadasPorRol;
        for (Map.Entry<String, Set<String>> entrada : marcadas.entrySet()) {
            String rol = entrada.getKey();
            if (!ROLES_CONOCIDOS.contains(rol)) {
                throw new IllegalArgumentException("Rol no reconocido.");
            }
            Set<String> elegidas = entrada.getValue();
            if (elegidas == null) {
                continue;
            }
            for (String nombre : elegidas) {
                HerramientaAsistente herramienta = porNombre.get(nombre);
                if (herramienta == null) {
                    throw new IllegalArgumentException("Una de las consultas enviadas ya no existe.");
                }
                if (!elegible(herramienta, rol)) {
                    throw new IllegalArgumentException("Una de las consultas no está permitida para ese rol.");
                }
            }
        }
        Map<String, AsistentePermisoRol> existentes = new LinkedHashMap<>();
        for (AsistentePermisoRol fila : repository.findAllByOrderByHerramientaAscRolAsc()) {
            existentes.put(clave(fila.getRol(), fila.getHerramienta()), fila);
        }
        List<AsistentePermisoRol> porGuardar = new ArrayList<>();
        for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
            Set<String> permitidas = marcadas.getOrDefault(rol.rol(), Set.of());
            for (HerramientaAsistente herramienta : herramientas) {
                AsistentePermisoRol fila = existentes.computeIfAbsent(clave(rol.rol(), herramienta.nombre()),
                        k -> nuevaFila(rol.rol(), herramienta.nombre()));
                boolean permitido = elegible(herramienta, rol.rol())
                        && permitidas != null
                        && permitidas.contains(herramienta.nombre());
                fila.setPermitido(permitido);
                porGuardar.add(fila);
            }
        }
        repository.saveAll(porGuardar);
    }

    /** Vuelve a escribir, de forma explícita, los permisos por defecto de cada herramienta. */
    @Transactional(rollbackFor = Exception.class)
    public void restablecer(Collection<HerramientaAsistente> herramientas) {
        Map<String, Set<String>> porDefecto = new LinkedHashMap<>();
        for (VistaPermisosAsistente.RolPermisoAsistente rol : ROLES) {
            Set<String> nombres = new LinkedHashSet<>();
            for (HerramientaAsistente herramienta : herramientas) {
                if (elegible(herramienta, rol.rol())) {
                    nombres.add(herramienta.nombre());
                }
            }
            porDefecto.put(rol.rol(), nombres);
        }
        guardar(porDefecto, herramientas);
    }

    private boolean permitido(Set<String> rolesValidos, HerramientaAsistente herramienta,
            Map<String, Boolean> guardados) {
        for (String rol : rolesValidos) {
            if (valor(rol, herramienta, guardados)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Valor efectivo de una combinación: nunca supera el techo de seguridad ({@link #elegible});
     * dentro de ese techo manda el valor guardado en BD (o {@code true} si aún no hay fila).
     */
    private boolean valor(String rol, HerramientaAsistente herramienta, Map<String, Boolean> guardados) {
        if (!elegible(herramienta, rol)) {
            return false;
        }
        Boolean guardado = guardados.get(clave(rol, herramienta.nombre()));
        return guardado != null ? guardado : true;
    }

    /**
     * Techo de seguridad y permiso por defecto de un rol solo, derivado del predicado de la
     * herramienta alineado con {@code SecurityConfig}. Ninguna fila en BD puede elevar un rol por
     * encima de este límite.
     */
    static boolean elegible(HerramientaAsistente herramienta, String rol) {
        if (herramienta == null || !ROLES_CONOCIDOS.contains(rol)) {
            return false;
        }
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

    private Map<String, Boolean> mapaGuardadoPara(Collection<String> roles) {
        Map<String, Boolean> guardados = new LinkedHashMap<>();
        for (AsistentePermisoRol fila : repository.findByRolIn(roles)) {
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
