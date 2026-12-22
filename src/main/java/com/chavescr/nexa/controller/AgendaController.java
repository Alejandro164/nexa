package com.chavescr.nexa.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.dto.FormularioPlanTrabajo;
import com.chavescr.nexa.dto.FormularioReunion;
import com.chavescr.nexa.entity.ActividadInstitucionalPropia;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.Recordatorio;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.service.ActividadInstitucionalService;
import com.chavescr.nexa.service.CalendarioService;
import com.chavescr.nexa.service.PlanTrabajoService;
import com.chavescr.nexa.service.RecordatorioService;
import com.chavescr.nexa.service.ReunionAgendaService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/agenda")
public class AgendaController {

    @Autowired
    private PlanTrabajoService planTrabajoService;

    @Autowired
    private RecordatorioService recordatorioService;

    @Autowired
    private ActividadInstitucionalService actividadInstitucionalService;

    @Autowired
    private CalendarioService calendarioService;

    @Autowired
    private ReunionAgendaService reunionService;

    // ─── CALENDARIO / TAREAS / ACTIVIDAD / RECORDATORIOS ───────

    @GetMapping("/calendario")
    public String calendario(@RequestParam(required = false) String vista,
            @RequestParam(required = false) String fecha,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);

        String vistaActual = (vista == null || vista.isBlank()) ? "mes" : vista;
        java.time.LocalDate referencia = parsearFecha(fecha);

        switch (vistaActual) {
            case "semana" -> model.addAttribute("semana",
                    calendarioService.construirSemana(direccionId, usuarioId, referencia));
            case "dia" -> model.addAttribute("dia",
                    calendarioService.construirDia(direccionId, usuarioId, referencia));
            case "agenda" -> model.addAttribute("agendaDias",
                    calendarioService.construirAgenda(direccionId, usuarioId, referencia));
            default -> model.addAttribute("semanas",
                    calendarioService.construirMes(direccionId, usuarioId, referencia));
        }

        model.addAttribute("miniSemanas", calendarioService.construirMesSimple(referencia));
        model.addAttribute("miniLabel", capitalizar(
                referencia.getMonth().getDisplayName(java.time.format.TextStyle.FULL, new java.util.Locale("es"))
                        + " " + referencia.getYear()));
        model.addAttribute("miniAnterior", referencia.minusMonths(1).toString());
        model.addAttribute("miniSiguiente", referencia.plusMonths(1).toString());

        model.addAttribute("vista", vistaActual);
        model.addAttribute("fechaRef", referencia.toString());
        model.addAttribute("tituloLabel", construirTituloLabel(vistaActual, referencia));
        model.addAttribute("hoyIso", java.time.LocalDate.now().toString());
        model.addAttribute("fechaAnterior", calcularAdyacente(vistaActual, referencia, -1).toString());
        model.addAttribute("fechaSiguiente", calcularAdyacente(vistaActual, referencia, 1).toString());

        return "agenda/calendario/calendario :: content";
    }

    private java.time.LocalDate parsearFecha(String fecha) {
        if (fecha == null || fecha.isBlank()) return java.time.LocalDate.now();
        try {
            return java.time.LocalDate.parse(fecha);
        } catch (java.time.format.DateTimeParseException e) {
            return java.time.LocalDate.now();
        }
    }

    private java.time.LocalDate calcularAdyacente(String vista, java.time.LocalDate referencia, int direccion) {
        return switch (vista) {
            case "semana" -> referencia.plusWeeks(direccion);
            case "dia" -> referencia.plusDays(direccion);
            default -> referencia.plusMonths(direccion);
        };
    }

    private String construirTituloLabel(String vista, java.time.LocalDate referencia) {
        java.util.Locale locale = new java.util.Locale("es");
        switch (vista) {
            case "semana" -> {
                java.time.LocalDate inicio = referencia.with(java.time.DayOfWeek.MONDAY);
                java.time.LocalDate fin = referencia.with(java.time.DayOfWeek.SUNDAY);
                java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM", locale);
                return capitalizar(inicio.format(fmt)) + " – " + capitalizar(fin.format(fmt)) + " " + fin.getYear();
            }
            case "dia" -> {
                String diaSemana = referencia.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
                String mes = referencia.getMonth().getDisplayName(java.time.format.TextStyle.FULL, locale);
                return capitalizar(diaSemana) + " " + referencia.getDayOfMonth() + " de " + mes + " de "
                        + referencia.getYear();
            }
            default -> {
                String mes = referencia.getMonth().getDisplayName(java.time.format.TextStyle.FULL, locale);
                return capitalizar(mes) + " " + referencia.getYear();
            }
        }
    }

    private String capitalizar(String texto) {
        return texto == null || texto.isEmpty() ? texto : Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    @GetMapping("/tareas")
    public String tareas(Model model, HttpSession session) {
        List<TareaPlanTrabajo> tareas = planTrabajoService.misTareas(requerirDireccion(session), requerirUsuario(session));
        model.addAttribute("tareas", tareas);
        model.addAttribute("planesTrabajo", tareas.stream().map(TareaPlanTrabajo::getPlanTrabajo)
                .filter(Objects::nonNull).distinct().toList());
        model.addAttribute("hayIndependientes", tareas.stream().anyMatch(t -> t.getPlanTrabajo() == null));
        return "agenda/tareas/tareas :: content";
    }

    @GetMapping("/reuniones")
    public String reuniones(Model model, HttpSession session) {
        cargarReuniones(model, session, null);
        return "agenda/reuniones/reuniones :: content";
    }

    private void cargarReuniones(Model model, HttpSession session, String bandeja) {
        var grupos = reunionService.listar(requerirDireccion(session), requerirUsuario(session));
        model.addAttribute("actualizar", bandeja != null);
        model.addAttribute("pendientes", grupos.getOrDefault("responder", List.of()));
        model.addAttribute("proximas", grupos.getOrDefault("proximas", List.of()));
        model.addAttribute("historial", grupos.getOrDefault("historial", List.of()));
        model.addAttribute("bandeja", bandeja != null ? bandeja
                : grupos.containsKey("responder") ? "responder" : "proximas");
    }

    @GetMapping("/reuniones/form")
    public String reunionesForm(@RequestParam(required = false) Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        model.addAttribute("hoy", reunionService.hoy());
        if (id != null) {
            try {
                var vista = reunionService.detalle(direccionId, usuarioId, id);
                if (!vista.isEditable()) throw new IllegalArgumentException("No puedes modificar esta reunión.");
                model.addAttribute("reunion", vista.reunion());
            } catch (IllegalArgumentException e) {
                model.addAttribute("error", e.getMessage());
                return "agenda/reuniones/detalle :: content";
            }
        } else {
            List<Usuario> estudiantes = reunionService.estudiantes(direccionId, usuarioId);
            model.addAttribute("estudiantes", estudiantes);
            if (estudiantes.size() == 1) {
                model.addAttribute("contactos", reunionService.contactos(direccionId, usuarioId, estudiantes.get(0).getId()));
            }
        }
        return "agenda/reuniones/formulario :: form-content";
    }

    @GetMapping("/reuniones/contactos")
    public String contactosReunion(@RequestParam Long estudianteId, Model model, HttpSession session) {
        try {
            model.addAttribute("contactos", reunionService.contactos(requerirDireccion(session),
                    requerirUsuario(session), estudianteId));
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorContactos", e.getMessage());
        }
        return "agenda/reuniones/formulario :: personas";
    }

    @PostMapping("/reuniones")
    public String guardarReunion(@ModelAttribute FormularioReunion datos, BindingResult resultado,
            Model model, HttpSession session, HttpServletResponse response) {
        try {
            if (resultado.hasErrors()) throw new IllegalArgumentException("Revisa los datos de la reunión.");
            reunionService.guardar(requerirDireccion(session), requerirUsuario(session), datos);
        } catch (IllegalArgumentException e) {
            return errorFormulario(e, model, response);
        }
        response.setHeader("HX-Trigger", datos.id() == null ? """
                {"notify":{"type":"success","message":"Solicitud de reunión enviada"}}""" : """
                {"notify":{"type":"success","message":"Reunión modificada y enviada para confirmación"}}""");
        cargarReuniones(model, session, "proximas");
        return "agenda/reuniones/reuniones :: panel";
    }

    @GetMapping("/reuniones/{id}/detalle")
    public String detalleReunion(@PathVariable Long id, Model model, HttpSession session) {
        try {
            model.addAttribute("vista", reunionService.detalle(requerirDireccion(session), requerirUsuario(session), id));
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "agenda/reuniones/detalle :: content";
    }

    @PostMapping("/reuniones/{id}")
    public String actualizarReunion(@PathVariable Long id, @RequestParam String accion,
            @RequestParam(required = false) Long revision,
            @RequestParam(required = false) String feedback, Model model, HttpSession session,
            HttpServletResponse response) {
        String bandeja;
        try {
            bandeja = reunionService.actualizar(requerirDireccion(session), requerirUsuario(session), id, revision, accion, feedback);
        } catch (IllegalArgumentException e) {
            return errorFormulario(e, model, response);
        }
        response.setHeader("HX-Trigger", "feedback".equals(accion) ? """
                {"notify":{"type":"success","message":"Feedback guardado"}}""" : """
                {"notify":{"type":"success","message":"Reunión actualizada"}}""");
        cargarReuniones(model, session, bandeja);
        return "agenda/reuniones/reuniones :: panel";
    }

    private String errorFormulario(IllegalArgumentException error, Model model, HttpServletResponse response) {
        response.setHeader("HX-Retarget", "#agenda-form-error");
        response.setHeader("HX-Reswap", "innerHTML");
        model.addAttribute("error", error.getMessage());
        return "agenda/index :: error-formulario";
    }

    @PutMapping("/tareas/{id}/estado")
    public String tareaEstado(@PathVariable Long id, @RequestParam TareaPlanTrabajo.EstadoTarea estado,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        try {
            planTrabajoService.cambiarEstadoTarea(direccionId, usuarioId, id, estado);
            response.setHeader("HX-Trigger", """
                    {"notify":{"type":"success","message":"Estado actualizado"}}""");
        } catch (IllegalArgumentException e) {
            response.setHeader("HX-Trigger", """
                    {"notify":{"type":"error","message":"No se pudo actualizar esta tarea"}}""");
        }
        model.addAttribute("tareas", planTrabajoService.misTareas(direccionId, usuarioId));
        return "agenda/tareas/tareas :: tabla-tareas";
    }

    @GetMapping("/actividad")
    public String actividad(Model model, HttpSession session, HttpServletRequest request) {
        cargarActividadesInstitucion(model, requerirDireccion(session), null, null, null, request);
        return "agenda/actividad/actividad :: content";
    }

    @GetMapping("/actividad/institucion")
    public String actividadInstitucion(@RequestParam(required = false) Integer mes,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String filtro,
            Model model, HttpSession session, HttpServletRequest request) {
        cargarActividadesInstitucion(model, requerirDireccion(session), mes, categoria, filtro, request);
        if ("actividad-institucion-tabla".equals(request.getHeader("HX-Target"))) {
            return "agenda/actividad/institucion/institucion :: tabla";
        }
        return "agenda/actividad/institucion/institucion :: content";
    }

    @GetMapping("/actividad/mep")
    public String actividadMep(@RequestParam(required = false) Integer mes,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String filtro,
            Model model, HttpSession session, HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        cargarActividadesMep(model, requerirDireccion(session), mes, categoria, filtro, request);
        if ("actividad-mep-tabla".equals(request.getHeader("HX-Target"))) {
            return "agenda/actividad/mep/mep :: tabla";
        }
        return "agenda/actividad/mep/mep :: content";
    }

    @GetMapping("/actividad/mep/{id}/titulo")
    public String actividadMepFormTitulo(@PathVariable String id, @RequestParam(defaultValue = "mep") String origen,
            Model model, HttpSession session, HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        model.addAttribute("evento", actividadInstitucionalService.obtenerEvento(requerirDireccion(session), id)
                .orElseThrow(() -> new IllegalArgumentException("La actividad del MEP no existe")));
        model.addAttribute("origen", origen);
        return "agenda/actividad/mep/titulo :: form-content";
    }

    /** Agrega la actividad del MEP al calendario de la institución, o cambia su título si ya estaba. */
    @PostMapping("/actividad/mep/{id}/seleccion")
    public String actividadMepSeleccionar(@PathVariable String id,
            @RequestParam(required = false) String titulo,
            @RequestParam(defaultValue = "mep") String origen,
            Model model, HttpSession session, HttpServletRequest request,
            HttpServletResponse response) {
        exigirDirectorOAdmin(request);
        Long direccionId = requerirDireccion(session);
        try {
            actividadInstitucionalService.seleccionarEventoMep(direccionId, requerirUsuario(session), id, titulo);
        } catch (IllegalArgumentException e) {
            response.setHeader("HX-Retarget", "#ag-modal");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute("error", e.getMessage());
            model.addAttribute("evento", actividadInstitucionalService.obtenerEvento(direccionId, id).orElse(null));
            model.addAttribute("origen", origen);
            return "agenda/actividad/mep/titulo :: form-content";
        }
        return actualizarActividades(model, direccionId, request, "mep".equals(origen));
    }

    @DeleteMapping("/actividad/mep/{id}/seleccion")
    public String actividadMepQuitar(@PathVariable String id,
            @RequestParam(required = false) Integer mes,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String filtro,
            Model model, HttpSession session, HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        Long direccionId = requerirDireccion(session);
        actividadInstitucionalService.quitarEventoMep(direccionId, id);
        // Se puede quitar desde la tabla de la institución o desde la del MEP.
        if ("actividad-institucion-tabla".equals(request.getHeader("HX-Target"))) {
            cargarActividadesInstitucion(model, direccionId, mes, categoria, filtro, request);
            return "agenda/actividad/institucion/institucion :: tabla";
        }
        cargarActividadesMep(model, direccionId, mes, categoria, filtro, request);
        return "agenda/actividad/mep/mep :: tabla";
    }

    @GetMapping("/actividad/detalle/{id}")
    public String actividadDetalle(@PathVariable String id, Model model, HttpSession session,
            HttpServletRequest request) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("evento", actividadInstitucionalService.obtenerEvento(direccionId, id).orElse(null));
        model.addAttribute("puedeCrearActividad", esDirectorOAdmin(request));
        return "agenda/actividad/actividad :: detalle-modal";
    }

    @GetMapping("/actividad/form")
    public String actividadFormCrear(Model model, HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        model.addAttribute("actividad", new ActividadInstitucionalPropia());
        return "agenda/actividad/formulario :: form-content";
    }

    @GetMapping("/actividad/form/{id}")
    public String actividadFormEditar(@PathVariable Long id, Model model, HttpSession session,
            HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        Long direccionId = requerirDireccion(session);
        model.addAttribute("actividad", actividadInstitucionalService.obtenerActividadPropiaEntidad(direccionId, id));
        return "agenda/actividad/formulario :: form-content";
    }

    @PostMapping("/actividad")
    public String actividadGuardar(
            @RequestParam(required = false) Long id,
            @RequestParam String titulo,
            @RequestParam(required = false) String descripcion,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate fechaInicio,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate fechaFin,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String enlace,
            Model model, HttpSession session, HttpServletRequest request,
            HttpServletResponse response) {
        exigirDirectorOAdmin(request);
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        try {
            actividadInstitucionalService.guardarActividadPropia(direccionId, usuarioId, id,
                    titulo, descripcion, fechaInicio, fechaFin, categoria, enlace);
            return actualizarActividades(model, direccionId, request, false);
        } catch (Exception e) {
            response.setHeader("HX-Retarget", "#ag-modal");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute("error", e.getMessage());
            ActividadInstitucionalPropia actividad = new ActividadInstitucionalPropia();
            actividad.setId(id);
            actividad.setTitulo(titulo);
            actividad.setDescripcion(descripcion);
            actividad.setFechaInicio(fechaInicio);
            actividad.setFechaFin(fechaFin);
            actividad.setCategoria(categoria);
            actividad.setEnlace(enlace);
            model.addAttribute("actividad", actividad);
            return "agenda/actividad/formulario :: form-content";
        }
    }

    @DeleteMapping("/actividad/{id}")
    public String actividadEliminar(@PathVariable Long id, Model model, HttpSession session,
            HttpServletRequest request) {
        exigirDirectorOAdmin(request);
        Long direccionId = requerirDireccion(session);
        actividadInstitucionalService.eliminarActividadPropia(direccionId, id);
        return actualizarActividades(model, direccionId, request, false);
    }

    @GetMapping("/recordatorios")
    public String recordatorios(Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        model.addAttribute("recordatorios", recordatorioService.listarRecordatorios(direccionId, usuarioId));
        return "agenda/recordatorio/recordatorios :: content";
    }

    @GetMapping("/recordatorios/form")
    public String recordatorioFormCrear(Model model) {
        model.addAttribute("recordatorio", new Recordatorio());
        return "agenda/recordatorio/formulario :: form-content";
    }

    @GetMapping("/recordatorios/form/{id}")
    public String recordatorioFormEditar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        model.addAttribute("recordatorio", recordatorioService.obtenerRecordatorio(direccionId, usuarioId, id));
        return "agenda/recordatorio/formulario :: form-content";
    }

    @PostMapping("/recordatorios")
    public String recordatorioGuardar(
            @RequestParam(required = false) Long id,
            @RequestParam String titulo,
            @RequestParam(required = false) String descripcion,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME) java.time.LocalDateTime fechaLimite,
            @RequestParam(required = false) Recordatorio.EstadoRecordatorio estado,
            Model model, HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        try {
            recordatorioService.guardarRecordatorio(direccionId, usuarioId, id, titulo, descripcion, fechaLimite, estado);
            model.addAttribute("recordatorios", recordatorioService.listarRecordatorios(direccionId, usuarioId));
            return "agenda/recordatorio/recordatorios :: tabla-recordatorios";
        } catch (Exception e) {
            response.setHeader("HX-Retarget", "#ag-modal");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute("error", e.getMessage());
            Recordatorio recordatorio = new Recordatorio();
            recordatorio.setId(id);
            recordatorio.setTitulo(titulo);
            recordatorio.setDescripcion(descripcion);
            recordatorio.setFechaLimite(fechaLimite);
            recordatorio.setEstado(estado);
            model.addAttribute("recordatorio", recordatorio);
            return "agenda/recordatorio/formulario :: form-content";
        }
    }

    @DeleteMapping("/recordatorios/{id}")
    public String recordatorioEliminar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        recordatorioService.eliminarRecordatorio(direccionId, usuarioId, id);
        model.addAttribute("recordatorios", recordatorioService.listarRecordatorios(direccionId, usuarioId));
        return "agenda/recordatorio/recordatorios :: tabla-recordatorios";
    }

    @PutMapping("/recordatorios/{id}/estado")
    public String recordatorioEstado(@PathVariable Long id,
            @RequestParam Recordatorio.EstadoRecordatorio estado,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Long usuarioId = requerirUsuario(session);
        recordatorioService.cambiarEstadoRecordatorio(direccionId, usuarioId, id, estado);
        model.addAttribute("recordatorios", recordatorioService.listarRecordatorios(direccionId, usuarioId));
        return "agenda/recordatorio/recordatorios :: tabla-recordatorios";
    }

    // ─── PLAN DE TRABAJO ─────────────────────────────────────────────

    @GetMapping("/plan-trabajo")
    public String planesTrabajo(Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("planesTrabajo", planTrabajoService.listarPlanesTrabajo(direccionId));
        return "agenda/plan-trabajo/contenido :: content";
    }

    @GetMapping({"/plan-trabajo/form", "/plan-trabajo/form/{id}"})
    public String planTrabajoForm(@PathVariable(required = false) Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        PlanTrabajo plan = id == null ? new PlanTrabajo() : planTrabajoService.obtenerPlanTrabajo(direccionId, id);
        List<Usuario> personal = new ArrayList<>(planTrabajoService.listarPersonalActivo(direccionId));
        // Conservar las asignaciones previas aunque alguien ya no esté en el selector de altas.
        var disponibles = personal.stream().map(Usuario::getId).collect(Collectors.toSet());
        plan.getMiembros().stream().map(m -> m.getUsuario()).filter(u -> !disponibles.contains(u.getId()))
                .forEach(personal::add);
        model.addAttribute("planTrabajo", plan);
        model.addAttribute("personal", personal);
        model.addAttribute("miembrosIds", plan.getMiembros().stream().map(m -> m.getUsuario().getId()).toList());
        model.addAttribute("tareas", id == null ? List.of() : planTrabajoService.tareasDelPlan(direccionId, id));
        return "agenda/plan-trabajo/formulario :: form-content";
    }

    @InitBinder("formularioPlanTrabajo")
    void configurarPlan(WebDataBinder binder) {
        binder.setDeclarativeBinding(true);
    }

    @PostMapping("/plan-trabajo")
    public String planTrabajoGuardar(@ModelAttribute FormularioPlanTrabajo datos, BindingResult resultado,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            if (resultado.hasErrors()) throw new IllegalArgumentException("Revisa los datos del plan y sus tareas");
            planTrabajoService.guardarPlanTrabajo(direccionId, datos);
        } catch (IllegalArgumentException e) {
            return errorFormulario(e, model, response);
        }
        response.setHeader("HX-Trigger", """
                {"notify":{"type":"success","message":"Plan de trabajo guardado"}}""");
        model.addAttribute("planesTrabajo", planTrabajoService.listarPlanesTrabajo(direccionId));
        return "agenda/plan-trabajo/contenido :: tabla-planes-trabajo";
    }

    @DeleteMapping("/plan-trabajo/{id}")
    public String planTrabajoEliminar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        planTrabajoService.eliminarPlanTrabajo(direccionId, id);
        model.addAttribute("planesTrabajo", planTrabajoService.listarPlanesTrabajo(direccionId));
        return "agenda/plan-trabajo/contenido :: tabla-planes-trabajo";
    }

    @PutMapping("/plan-trabajo/{id}/toggle")
    public String planTrabajoToggleActivo(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        planTrabajoService.toggleActivoPlanTrabajo(direccionId, id);
        model.addAttribute("planesTrabajo", planTrabajoService.listarPlanesTrabajo(direccionId));
        return "agenda/plan-trabajo/contenido :: tabla-planes-trabajo";
    }

    @GetMapping("/plan-trabajo/buscar")
    public String planTrabajoBuscar(@RequestParam String filtro, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("planesTrabajo", planTrabajoService.buscarPlanesTrabajo(direccionId, filtro));
        return "agenda/plan-trabajo/contenido :: tabla-planes-trabajo";
    }

    @GetMapping("/plan-trabajo/{id}/detalle")
    public String planTrabajoDetalle(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("planTrabajo", planTrabajoService.obtenerPlanTrabajo(direccionId, id));
        model.addAttribute("tareas", planTrabajoService.tareasDelPlan(direccionId, id));
        return "agenda/plan-trabajo/detalle :: content";
    }

    // ─── HELPERS ───────────────────────────────────────────────

    private Long direccionId(HttpSession session) {
        return (Long) session.getAttribute("SESSION_DIRECCION_ID");
    }

    private Long requerirDireccion(HttpSession session) {
        Long id = direccionId(session);
        if (id == null) throw new DireccionNoSeleccionadaException();
        return id;
    }

    private Long requerirUsuario(HttpSession session) {
        Long id = (Long) session.getAttribute("SESSION_USUARIO_ID");
        if (id == null) throw new IllegalArgumentException("No hay usuario en sesión");
        return id;
    }

    private String actualizarActividades(Model model, Long direccionId, HttpServletRequest request, boolean mep) {
        String valor = request.getParameter("mesFiltro");
        Integer mes = valor != null && valor.matches("([1-9]|1[0-2])") ? Integer.valueOf(valor) : null;
        String categoria = request.getParameter("categoriaFiltro");
        String texto = request.getParameter("textoFiltro");
        if (mep) {
            cargarActividadesMep(model, direccionId, mes, categoria, texto, request);
            return "agenda/actividad/mep/mep :: tabla";
        }
        cargarActividadesInstitucion(model, direccionId, mes, categoria, texto, request);
        return "agenda/actividad/institucion/institucion :: tabla";
    }

    private void cargarActividadesInstitucion(Model model, Long direccionId, Integer mes, String categoria,
            String filtro, HttpServletRequest request) {
        model.addAttribute("eventos", actividadInstitucionalService.buscarEventosInstitucion(direccionId, mes, categoria, filtro));
        model.addAttribute("categorias", actividadInstitucionalService.listarCategoriasInstitucion(direccionId));
        cargarFiltrosActividad(model, mes, categoria, filtro, request);
    }

    private void cargarActividadesMep(Model model, Long direccionId, Integer mes, String categoria,
            String filtro, HttpServletRequest request) {
        model.addAttribute("eventos", actividadInstitucionalService.buscarEventosMep(direccionId, mes, categoria, filtro));
        model.addAttribute("categorias", actividadInstitucionalService.listarCategoriasMep());
        cargarFiltrosActividad(model, mes, categoria, filtro, request);
    }

    private void cargarFiltrosActividad(Model model, Integer mes, String categoria, String filtro,
            HttpServletRequest request) {
        model.addAttribute("meses", ActividadInstitucionalService.MESES);
        model.addAttribute("mesSel", mes);
        model.addAttribute("categoriaSel", categoria);
        model.addAttribute("filtro", filtro);
        model.addAttribute("puedeCrearActividad", esDirectorOAdmin(request));
    }

    private boolean esDirectorOAdmin(HttpServletRequest request) {
        return request.isUserInRole("ROLE_ADMIN") || request.isUserInRole("ROLE_DIRECTOR");
    }

    private void exigirDirectorOAdmin(HttpServletRequest request) {
        if (!esDirectorOAdmin(request)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Solo Director o Admin pueden crear o modificar actividades institucionales");
        }
    }
}
