package com.chavescr.nexa.controller;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.dto.PermisosEfectivosNube;
import com.chavescr.nexa.entity.CicloEducativo;
import com.chavescr.nexa.entity.ComponenteEvaluacion;
import com.chavescr.nexa.entity.DestinoRebajaAsistencia;
import com.chavescr.nexa.entity.DiaLaboral;
import com.chavescr.nexa.entity.ModoAsistencia;
import com.chavescr.nexa.entity.QuienRegistraPuntosBoleta;
import com.chavescr.nexa.entity.TipoMateria;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.service.AlmacenObjetos;
import com.chavescr.nexa.service.CalculoRebaja;
import com.chavescr.nexa.service.ComponenteEvaluacionService;
import com.chavescr.nexa.service.ConfiguracionDireccionService;
import com.chavescr.nexa.service.EscalaEvaluacionService;
import com.chavescr.nexa.service.EscalaNotasService;
import com.chavescr.nexa.service.NubePermisoService;
import com.chavescr.nexa.service.RebajaConductaService;
import com.chavescr.nexa.service.TipoMateriaService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/configuracion-institucional")
public class ConfiguracionInstitucionalController {

    @Autowired
    private ConfiguracionDireccionService service;

    @Autowired
    private ComponenteEvaluacionService componenteEvaluacionService;

    @Autowired
    private TipoMateriaService tipoMateriaService;

    @Autowired
    private EscalaNotasService escalaNotasService;

    @Autowired
    private EscalaEvaluacionService escalaEvaluacionService;

    @Autowired
    private RebajaConductaService rebajaConductaService;

    @Autowired
    private NubePermisoService nubePermisoService;

    @Autowired
    private AlmacenObjetos almacenObjetos;

    private static final Set<String> TABS_CONFIGURACION = Set.of(
            "jornada", "componentes", "tipos-materia", "escala-notas", "cargas", "nube");

    private static final ObjectMapper JSON = new ObjectMapper();

    @GetMapping
    public String index(@RequestParam(required = false) String tab,
            Model model, HttpServletRequest request, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarJornada(model, direccionId);
        cargarComponentes(model, direccionId);
        cargarTiposMateria(model, direccionId);
        cargarEscala(model, direccionId, null);
        cargarPermisosNube(model, direccionId, request.isUserInRole("ROLE_ADMIN"));
        String solicitada = tab == null ? "" : tab.trim().toLowerCase();
        String tabNormalizada = TABS_CONFIGURACION.contains(solicitada) ? solicitada : "jornada";
        model.addAttribute("tabInicial", tabNormalizada);
        if ("true".equals(request.getHeader("HX-Request"))) {
            return "configuracion-institucional/index :: htmx-content";
        }
        return "configuracion-institucional/index";
    }

    @GetMapping("/jornada")
    public String jornada(Model model, HttpSession session) {
        cargarJornada(model, requerirDireccion(session));
        return "configuracion-institucional/jornada/jornada :: content";
    }

    @PostMapping("/jornada")
    public String guardarJornada(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime inicioJornada,
            @RequestParam Integer minutosLeccion,
            @RequestParam(required = false) String bloquesJornada,
            @RequestParam(name = "dias", required = false) List<String> dias,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            service.guardar(direccionId, inicioJornada, minutosLeccion, bloquesJornada, dias);
            cargarJornada(model, direccionId);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Jornada lectiva actualizada\"}}");
        } catch (IllegalArgumentException e) {
            cargarJornada(model, direccionId);
            notificarError(response, e.getMessage());
        }
        return "configuracion-institucional/jornada/jornada :: content";
    }

    @GetMapping("/componentes")
    public String componentes(Model model, HttpSession session) {
        cargarComponentes(model, requerirDireccion(session));
        return "configuracion-institucional/componentes/componentes :: content";
    }

    @GetMapping("/componentes/form")
    public String nuevoComponente(Model model, HttpSession session) {
        cargarFormularioComponente(model, requerirDireccion(session), new ComponenteEvaluacion());
        return "configuracion-institucional/componentes/formulario :: form-content";
    }

    @GetMapping("/componentes/form/{id}")
    public String editarComponente(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarFormularioComponente(model, direccionId, componenteEvaluacionService.obtener(direccionId, id));
        return "configuracion-institucional/componentes/formulario :: form-content";
    }

    /** Solo se copian nombre, descripción, porcentajes y estado; dirección y orden los pone el servicio. */
    @PostMapping("/componentes")
    public String guardarComponente(@ModelAttribute ComponenteEvaluacion componente,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            componenteEvaluacionService.guardar(direccionId, componente);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Componente guardado\",\"cerrarModal\":true}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarComponentes(model, direccionId);
        return "configuracion-institucional/componentes/componentes :: content";
    }

    @DeleteMapping("/componentes/{id}")
    public String eliminarComponente(@PathVariable Long id,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            componenteEvaluacionService.eliminar(direccionId, id);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Componente eliminado\"}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarComponentes(model, direccionId);
        return "configuracion-institucional/componentes/componentes :: content";
    }

    @GetMapping("/tipos-materia")
    public String tiposMateria(Model model, HttpSession session) {
        cargarTiposMateria(model, requerirDireccion(session));
        return "configuracion-institucional/tipos-materia/tipos-materia :: content";
    }

    @GetMapping("/tipos-materia/form")
    public String nuevoTipoMateria(Model model) {
        model.addAttribute("tipoMateria", new TipoMateria());
        return "configuracion-institucional/tipos-materia/formulario :: form-content";
    }

    @GetMapping("/tipos-materia/form/{id}")
    public String editarTipoMateria(@PathVariable Long id, Model model, HttpSession session) {
        model.addAttribute("tipoMateria", tipoMateriaService.obtener(requerirDireccion(session), id));
        return "configuracion-institucional/tipos-materia/formulario :: form-content";
    }

    @PostMapping("/tipos-materia")
    public String guardarTipoMateria(@RequestParam(required = false) Long id, @RequestParam String nombre,
            @RequestParam(defaultValue = "false") boolean activo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            if (id == null) {
                tipoMateriaService.crear(direccionId, nombre, activo);
            } else {
                tipoMateriaService.actualizar(direccionId, id, nombre, activo);
            }
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Tipo de materia guardado\",\"cerrarModal\":true}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarTiposMateria(model, direccionId);
        return "configuracion-institucional/tipos-materia/tipos-materia :: content";
    }

    @DeleteMapping("/tipos-materia/{id}")
    public String eliminarTipoMateria(@PathVariable Long id,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            tipoMateriaService.eliminar(direccionId, id);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Tipo de materia eliminado\"}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarTiposMateria(model, direccionId);
        return "configuracion-institucional/tipos-materia/tipos-materia :: content";
    }

    @GetMapping("/escala-notas")
    public String escalaNotas(@RequestParam(required = false) CicloEducativo ciclo, Model model, HttpSession session) {
        cargarEscala(model, requerirDireccion(session), ciclo);
        return "configuracion-institucional/escala-notas/escala-notas :: content";
    }

    /** Guarda la escala de notas y las rebajas juntas; si una no es válida, no se guarda ninguna. */
    @PostMapping("/escala-notas")
    public String guardarEscala(
            @RequestParam CicloEducativo ciclo,
            @RequestParam Integer notaMinima,
            @RequestParam Integer notaMaxima,
            @RequestParam Integer decimales,
            @RequestParam Integer notaAprobacion,
            @RequestParam String tramos,
            @RequestParam String rebajas,
            @RequestParam QuienRegistraPuntosBoleta quienRegistraPuntosBoleta,
            @RequestParam ModoAsistencia modoAsistencia,
            @RequestParam(required = false) DestinoRebajaAsistencia destinoRebajaAsistencia,
            @RequestParam Integer tardiasPorAusencia,
            @RequestParam(defaultValue = "0") Integer justificadasPorAusencia,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            escalaEvaluacionService.guardar(direccionId, ciclo, notaMinima, notaMaxima, decimales, notaAprobacion,
                    tramos, rebajas, quienRegistraPuntosBoleta, modoAsistencia, destinoRebajaAsistencia,
                    tardiasPorAusencia, justificadasPorAusencia);
            response.setHeader("HX-Trigger", "{\"institucionalGuardado\":{\"mensaje\":\"Escala del "
                    + escaparJson(ciclo.getEtiqueta()) + " y rebajas actualizadas\"}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarEscala(model, direccionId, ciclo);
        return "configuracion-institucional/escala-notas/escala-notas :: content";
    }

    @GetMapping("/nube")
    public String permisosNube(Model model, HttpSession session, HttpServletRequest request) {
        cargarPermisosNube(model, requerirDireccion(session), request.isUserInRole("ROLE_ADMIN"));
        return "configuracion-institucional/nube/nube :: content";
    }

    @PostMapping("/nube")
    public String guardarPermisosNube(@RequestParam Map<String, String> params,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        boolean esAdmin = request.isUserInRole("ROLE_ADMIN");
        if (!almacenObjetos.configurado()) {
            notificarError(response, "El almacenamiento en la nube no está configurado.");
            cargarPermisosNube(model, direccionId, esAdmin);
            return "configuracion-institucional/nube/nube :: content";
        }
        Map<String, PermisosEfectivosNube> solicitados = new LinkedHashMap<>();
        for (String rol : NubePermisoService.rolesConfigurables()) {
            boolean ver = "true".equalsIgnoreCase(params.get("perm_" + rol + "_ver"));
            boolean verTodos = "true".equalsIgnoreCase(params.get("perm_" + rol + "_verTodos"));
            boolean subir = "true".equalsIgnoreCase(params.get("perm_" + rol + "_subir"));
            boolean modificar = "true".equalsIgnoreCase(params.get("perm_" + rol + "_modificar"));
            boolean eliminar = "true".equalsIgnoreCase(params.get("perm_" + rol + "_eliminar"));
            boolean compartir = "true".equalsIgnoreCase(params.get("perm_" + rol + "_compartir"));
            solicitados.put(rol, new PermisosEfectivosNube(ver, verTodos, subir, modificar, eliminar, compartir));
        }
        try {
            nubePermisoService.guardarMatriz(direccionId, solicitados, esAdmin);
            response.setHeader("HX-Trigger",
                    "{\"institucionalGuardado\":{\"mensaje\":\"Permisos de Nube Nexa actualizados\"}}");
        } catch (IllegalArgumentException e) {
            notificarError(response, e.getMessage());
        }
        cargarPermisosNube(model, direccionId, esAdmin);
        return "configuracion-institucional/nube/nube :: content";
    }

    private void cargarPermisosNube(Model model, Long direccionId, boolean esAdmin) {
        model.addAttribute("permisosNubeRoles", nubePermisoService.matriz(direccionId, esAdmin));
        model.addAttribute("nubeR2Configurado", almacenObjetos.configurado());
        model.addAttribute("esAdminPermisosNube", esAdmin);
    }

    private void cargarJornada(Model model, Long direccionId) {
        model.addAttribute("configJornada", service.obtener(direccionId));
        model.addAttribute("diasCatalogo", DiaLaboral.CATALOGO);
    }

    private void cargarComponentes(Model model, Long direccionId) {
        model.addAttribute("componentesEvaluacion", componenteEvaluacionService.listar(direccionId));
        model.addAttribute("materiasPorComponente", componenteEvaluacionService.contarMaterias(direccionId));
        model.addAttribute("asistenciaCuenta", rebajaConductaService.asistenciaRebajaComponente(direccionId));
    }

    private void cargarFormularioComponente(Model model, Long direccionId, ComponenteEvaluacion componente) {
        model.addAttribute("componente", componente);
        model.addAttribute("rubrosInicialesJson", rubrosInicialesJson(componente));
        model.addAttribute("materiasDelComponente", componente.getId() == null ? 0L
                : componenteEvaluacionService.contarMaterias(direccionId).getOrDefault(componente.getId(), 0L));
        model.addAttribute("asistenciaCuenta", rebajaConductaService.asistenciaRebajaComponente(direccionId));
    }

    private void cargarTiposMateria(Model model, Long direccionId) {
        model.addAttribute("tiposMateria", tipoMateriaService.listar(direccionId));
    }

    /** Sin ciclo pedido, abre el primero que tenga secciones (o el Primer Ciclo). */
    private void cargarEscala(Model model, Long direccionId, CicloEducativo ciclo) {
        Map<CicloEducativo, Long> secciones = escalaNotasService.seccionesPorCiclo(direccionId);
        CicloEducativo seleccionado = ciclo != null ? ciclo
                : secciones.entrySet().stream()
                        .filter(entrada -> entrada.getValue() > 0)
                        .map(Map.Entry::getKey)
                        .findFirst()
                        .orElse(CicloEducativo.PRIMER_CICLO);
        model.addAttribute("ciclos", CicloEducativo.values());
        model.addAttribute("cicloSeleccionado", seleccionado);
        model.addAttribute("seccionesPorCiclo", secciones);
        model.addAttribute("escalaNotas", escalaNotasService.obtener(direccionId, seleccionado));
        model.addAttribute("rebajaConducta", rebajaConductaService.obtener(direccionId));
        model.addAttribute("tablaAsistencia", CalculoRebaja.tramosAsistencia());
    }

    /**
     * El cupo 1 es la asistencia y conserva el nombre. Al crear solo va esa fila.
     * Al editar, después van los cupos 2 a 7 que ya tienen porcentaje.
     */
    private String rubrosInicialesJson(ComponenteEvaluacion componente) {
        List<Map<String, Object>> rubros = new ArrayList<>();
        Map<String, Object> asistencia = new LinkedHashMap<>();
        asistencia.put("slot", "asistencia");
        asistencia.put("campo", "asistencia");
        asistencia.put("campoEmoji", "emojiAsistencia");
        asistencia.put("fijo", true);
        asistencia.put("emoji", componente.getEmojiAsistencia() == null ? "" : componente.getEmojiAsistencia());
        asistencia.put("porcentaje", componente.getId() == null ? null : componente.getAsistencia());
        rubros.add(asistencia);
        if (componente.getId() != null) {
            fila(rubros, "componente2", "nombreComponente2", "emojiComponente2", componente.getComponente2(),
                    componente.getNombreComponente2(), componente.getEmojiComponente2());
            fila(rubros, "componente3", "nombreComponente3", "emojiComponente3", componente.getComponente3(),
                    componente.getNombreComponente3(), componente.getEmojiComponente3());
            fila(rubros, "componente4", "nombreComponente4", "emojiComponente4", componente.getComponente4(),
                    componente.getNombreComponente4(), componente.getEmojiComponente4());
            fila(rubros, "componente5", "nombreComponente5", "emojiComponente5", componente.getComponente5(),
                    componente.getNombreComponente5(), componente.getEmojiComponente5());
            fila(rubros, "componente6", "nombreComponente6", "emojiComponente6", componente.getComponente6(),
                    componente.getNombreComponente6(), componente.getEmojiComponente6());
            fila(rubros, "componente7", "nombreComponente7", "emojiComponente7", componente.getComponente7(),
                    componente.getNombreComponente7(), componente.getEmojiComponente7());
        }
        try {
            return JSON.writeValueAsString(rubros);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo preparar el formulario del componente", e);
        }
    }

    private static void fila(List<Map<String, Object>> rubros, String slot, String campoNombre, String campoEmoji,
            Integer porcentaje, String nombre, String emoji) {
        if (porcentaje == null || porcentaje <= 0) {
            return;
        }
        Map<String, Object> fila = new LinkedHashMap<>();
        fila.put("slot", slot);
        fila.put("campo", slot);
        fila.put("campoNombre", campoNombre);
        fila.put("campoEmoji", campoEmoji);
        fila.put("fijo", false);
        fila.put("nombre", nombre == null ? "" : nombre);
        fila.put("emoji", emoji == null ? "" : emoji);
        fila.put("porcentaje", porcentaje);
        rubros.add(fila);
    }

    private Long requerirDireccion(HttpSession session) {
        Long direccionId = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        if (direccionId == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return direccionId;
    }

    private void notificarError(HttpServletResponse response, String mensaje) {
        response.setHeader("HX-Trigger", "{\"institucionalError\":{\"mensaje\":\"" + escaparJson(mensaje) + "\"}}");
    }

    private String escaparJson(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
