package com.chavescr.nexa.controller;

import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.entity.Aula;
import com.chavescr.nexa.entity.ConfiguracionDireccion;
import com.chavescr.nexa.entity.HorarioLeccion;
import com.chavescr.nexa.entity.CicloEducativo;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.chavescr.nexa.service.ConfiguracionAcademicaService;

import org.springframework.beans.factory.annotation.Autowired;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/configuracion-academica")
public class ConfiguracionAcademicaController {

    @Autowired
    private ConfiguracionAcademicaService service;

    private static final Set<String> TABS_ACADEMICA = Set.of(
            "periodos", "niveles", "materias", "aulas", "horario", "subgrupos");

    @GetMapping
    public String configuracionAcademica(@RequestParam(required = false) String tab,
            Model model, HttpServletRequest request, HttpSession session) {
        Long direccionId = requerirDireccion(session);

        cargarPagina(model, direccionId);
        String solicitada = tab == null ? "" : tab.trim().toLowerCase();
        String tabNormalizada = TABS_ACADEMICA.contains(solicitada) ? solicitada : "periodos";
        model.addAttribute("tabInicial", tabNormalizada);
        if ("true".equals(request.getHeader("HX-Request"))) {
            return "configuracion-academica/index :: htmx-content";
        }
        return "configuracion-academica/index";
    }

    @GetMapping("/periodos/form")
    public String nuevoPeriodo(Model model) {
        model.addAttribute("periodo", new PeriodoAcademico());
        return "configuracion-academica/periodos/form :: form-content";
    }

    @GetMapping("/periodos/form/{id}")
    public String editarPeriodo(@PathVariable Long id, Model model, HttpSession session) {
        model.addAttribute("periodo", service.obtenerPeriodo(requerirDireccion(session), id));
        return "configuracion-academica/periodos/form :: form-content";
    }

    @PostMapping("/periodos")
    public String guardarPeriodo(@ModelAttribute PeriodoAcademico periodo, Model model,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            service.guardarPeriodo(direccionId, periodo);
        } catch (IllegalArgumentException e) {
            model.addAttribute("periodos", service.listarPeriodos(direccionId));
            notificarError(response, e.getMessage());
            return "configuracion-academica/periodos/periodos :: content";
        }
        model.addAttribute("periodos", service.listarPeriodos(direccionId));
        notificarGuardado(response, "Período guardado correctamente");
        return "configuracion-academica/periodos/periodos :: content";
    }

    @DeleteMapping("/periodos/{id}")
    public String eliminarPeriodo(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        service.eliminarPeriodo(direccionId, id);
        model.addAttribute("periodos", service.listarPeriodos(direccionId));
        return "configuracion-academica/periodos/periodos :: content";
    }

    @GetMapping("/niveles/form")
    public String nuevoNivel(Model model) {
        model.addAttribute("nivel", new NivelAcademico());
        model.addAttribute("ciclos", CicloEducativo.values());
        return "configuracion-academica/niveles/form :: form-content";
    }

    @GetMapping("/niveles/form/{id}")
    public String editarNivel(@PathVariable Long id, Model model, HttpSession session) {
        model.addAttribute("nivel", service.obtenerNivel(requerirDireccion(session), id));
        model.addAttribute("ciclos", CicloEducativo.values());
        return "configuracion-academica/niveles/form :: form-content";
    }

    @PostMapping("/niveles")
    public String guardarNivel(@ModelAttribute NivelAcademico nivel, Model model,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        service.guardarNivel(direccionId, nivel);
        model.addAttribute("niveles", service.listarNiveles(direccionId));
        notificarGuardado(response, "Nivel guardado correctamente");
        return "configuracion-academica/niveles/niveles :: content";
    }

    @DeleteMapping("/niveles/{id}")
    public String eliminarNivel(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        service.eliminarNivel(direccionId, id);
        model.addAttribute("niveles", service.listarNiveles(direccionId));
        return "configuracion-academica/niveles/niveles :: content";
    }

    @GetMapping("/materias/form")
    public String nuevaMateria(Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("materia", new Materia());
        model.addAttribute("tiposMateria", service.listarTiposMateriaActivos(direccionId));
        model.addAttribute("componentesEvaluacion", service.listarComponentesEvaluacionActivos(direccionId));
        return "configuracion-academica/materias/form :: form-content";
    }

    @GetMapping("/materias/form/{id}")
    public String editarMateria(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("materia", service.obtenerMateria(direccionId, id));
        model.addAttribute("tiposMateria", service.listarTiposMateriaActivos(direccionId));
        model.addAttribute("componentesEvaluacion", service.listarComponentesEvaluacionActivos(direccionId));
        return "configuracion-academica/materias/form :: form-content";
    }

    @PostMapping("/materias")
    public String guardarMateria(@ModelAttribute Materia materia, Model model,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        service.guardarMateria(direccionId, materia);
        model.addAttribute("materias", service.listarMaterias(direccionId));
        notificarGuardado(response, "Materia guardada correctamente");
        return "configuracion-academica/materias/materias :: content";
    }

    @DeleteMapping("/materias/{id}")
    public String eliminarMateria(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        service.eliminarMateria(direccionId, id);
        model.addAttribute("materias", service.listarMaterias(direccionId));
        return "configuracion-academica/materias/materias :: content";
    }

    @GetMapping("/aulas/form")
    public String nuevaAula(Model model) {
        model.addAttribute("aula", new Aula());
        model.addAttribute("tiposAula", service.listarTiposAulaActivos());
        return "configuracion-academica/aulas/form :: form-content";
    }

    @GetMapping("/aulas/form/{id}")
    public String editarAula(@PathVariable Long id, Model model, HttpSession session) {
        model.addAttribute("aula", service.obtenerAula(requerirDireccion(session), id));
        model.addAttribute("tiposAula", service.listarTiposAulaActivos());
        return "configuracion-academica/aulas/form :: form-content";
    }

    @PostMapping("/aulas")
    public String guardarAula(@ModelAttribute Aula aula, Model model,
            HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            service.guardarAula(direccionId, aula);
        } catch (IllegalArgumentException e) {
            model.addAttribute("aulas", service.listarAulas(direccionId));
            notificarError(response, e.getMessage());
            return "configuracion-academica/aulas/aulas :: content";
        }
        model.addAttribute("aulas", service.listarAulas(direccionId));
        notificarGuardado(response, "Aula guardada correctamente");
        return "configuracion-academica/aulas/aulas :: content";
    }

    @DeleteMapping("/aulas/{id}")
    public String eliminarAula(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        service.eliminarAula(direccionId, id);
        model.addAttribute("aulas", service.listarAulas(direccionId));
        return "configuracion-academica/aulas/aulas :: content";
    }

    @GetMapping("/horario")
    public String horario(@RequestParam(required = false) Long periodoId,
            @RequestParam(required = false) Long nivelId,
            @RequestParam(required = false) Long tipoBloqueoId, Model model, HttpSession session) {
        cargarHorario(model, requerirDireccion(session), periodoId, nivelId, tipoBloqueoId);
        return "configuracion-academica/horario/horario :: content";
    }

    @GetMapping("/horario/form")
    public String formularioHorario(@RequestParam Long periodoId,
            @RequestParam Long nivelId,
            @RequestParam String dia,
            @RequestParam Integer numeroLeccion,
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) Long tipoBloqueoId,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        HorarioLeccion leccion;
        if (id != null) {
            leccion = service.obtenerLeccionPorId(direccionId, id);
        } else {
            leccion = new HorarioLeccion();
            leccion.setDia(dia);
            leccion.setNumeroLeccion(numeroLeccion);
        }
        ConfiguracionDireccion config = service.obtenerConfiguracion(direccionId);
        if (!config.getDias().contains(dia) || !config.getLecciones().contains(numeroLeccion)) {
            throw new IllegalArgumentException("Día o número de lección inválido");
        }
        model.addAttribute("leccion", leccion);
        model.addAttribute("franja", config.franjas().get(numeroLeccion));
        model.addAttribute("configJornada", config);
        model.addAttribute("periodoId", periodoId);
        model.addAttribute("nivelId", nivelId);
        model.addAttribute("tipoBloqueoId", tipoBloqueoId);
        Long materiaId = leccion.getMateria() != null ? leccion.getMateria().getId() : null;
        Long docenteId = leccion.getDocente() != null ? leccion.getDocente().getId() : null;
        var tipoBloqueado = service.tipoBloqueado(direccionId, periodoId, nivelId, dia, numeroLeccion)
                .orElse(null);
        var materias = service.listarMateriasDisponibles(
                direccionId, nivelId, periodoId, dia, numeroLeccion);
        Long materiaActualId = materiaId;
        if (materiaActualId != null && materias.stream().noneMatch(materia -> materia.getId().equals(materiaActualId))) {
            materiaId = null;
            docenteId = null;
        } else if (materiaActualId == null && materias.size() == 1) {
            materiaId = materias.get(0).getId();
        }
        model.addAttribute("materiaId", materiaId);
        model.addAttribute("docenteSeleccionadoId", docenteId);
        model.addAttribute("tipoMateriaBloqueada", tipoBloqueado);
        model.addAttribute("materias", materias);
        model.addAttribute("docentes", service.listarDocentesDisponibles(
                direccionId, materiaId, docenteId, periodoId, dia, numeroLeccion, id));
        model.addAttribute("docentesAsociadosVacios",
                service.listarDocentesPorMateria(direccionId, materiaId, docenteId).isEmpty());
        Long aulaId = leccion.getAula() != null ? leccion.getAula().getId() : null;
        model.addAttribute("aulas", service.listarAulasDisponibles(
                direccionId, aulaId, periodoId, dia, numeroLeccion, id));
        model.addAttribute("aulasActivasVacias", service.listarAulasActivas(direccionId).isEmpty());
        if (id == null && numeroLeccion != null && numeroLeccion > 1) {
            var resumenAnterior = service.obtenerResumenLeccionAnterior(
                    direccionId, periodoId, nivelId, dia, numeroLeccion);
            model.addAttribute("leccionesAnteriores", resumenAnterior.lecciones());
            model.addAttribute("yaCopiadaAnterior", resumenAnterior.yaCopiada());
        } else {
            model.addAttribute("leccionesAnteriores", java.util.List.of());
            model.addAttribute("yaCopiadaAnterior", false);
        }
        return "configuracion-academica/horario/form :: form-content";
    }

    @GetMapping("/horario/docentes")
    public String docentesPorMateria(@RequestParam(required = false) Long materiaId,
            @RequestParam Long periodoId,
            @RequestParam String dia,
            @RequestParam Integer numeroLeccion,
            @RequestParam(required = false) Long id,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("materiaId", materiaId);
        model.addAttribute("docenteSeleccionadoId", null);
        model.addAttribute("docentesAsociadosVacios",
                service.listarDocentesPorMateria(direccionId, materiaId, null).isEmpty());
        model.addAttribute("docentes", service.listarDocentesDisponibles(
                direccionId, materiaId, null, periodoId, dia, numeroLeccion, id));
        return "configuracion-academica/horario/form :: docentes-select";
    }

    @PostMapping("/horario")
    public String guardarHorario(@RequestParam(required = false) Long id,
            @RequestParam Long periodoId,
            @RequestParam Long nivelId,
            @RequestParam Long materiaId,
            @RequestParam Long docenteId,
            @RequestParam Long aulaId,
            @RequestParam String dia,
            @RequestParam Integer numeroLeccion,
            @RequestParam(required = false) Long tipoBloqueoId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            service.guardarLeccion(direccionId, id, periodoId, nivelId, materiaId, docenteId, aulaId,
                    dia, numeroLeccion);
        } catch (IllegalArgumentException e) {
            cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
            notificarError(response, e.getMessage());
            return "configuracion-academica/horario/horario :: content";
        }
        cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
        notificarGuardado(response, "Lección asignada correctamente");
        return "configuracion-academica/horario/horario :: content";
    }

    @PostMapping("/horario/copiar-anterior")
    public String copiarLeccionAnterior(@RequestParam Long periodoId,
            @RequestParam Long nivelId,
            @RequestParam String dia,
            @RequestParam Integer numeroLeccion,
            @RequestParam(required = false) Long tipoBloqueoId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        ConfiguracionAcademicaService.ResultadoCopiaAnterior resultado;
        try {
            resultado = service.copiarLeccionAnterior(direccionId, periodoId, nivelId, dia, numeroLeccion);
        } catch (IllegalArgumentException e) {
            cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
            notificarError(response, e.getMessage());
            return "configuracion-academica/horario/horario :: content";
        }
        cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
        String mensaje = resultado.esSubgrupo()
                ? "Lección anterior copiada con sus subgrupos correctamente"
                : "Lección anterior copiada correctamente";
        notificarGuardado(response, mensaje);
        return "configuracion-academica/horario/horario :: content";
    }

    @DeleteMapping("/horario/{id}")
    public String eliminarHorario(@PathVariable Long id,
            @RequestParam Long periodoId,
            @RequestParam Long nivelId,
            @RequestParam(required = false) Long tipoBloqueoId,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        service.eliminarLeccion(direccionId, id);
        cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
        return "configuracion-academica/horario/horario :: content";
    }

    @PostMapping("/horario/bloqueo")
    public String alternarBloqueoSeccion(@RequestParam Long periodoId,
            @RequestParam Long nivelId,
            @RequestParam String dia,
            @RequestParam Integer numeroLeccion,
            @RequestParam Long tipoMateriaId,
            @RequestParam(required = false) Long tipoBloqueoId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            service.alternarBloqueoSeccion(direccionId, periodoId, nivelId, dia, numeroLeccion, tipoMateriaId);
        } catch (IllegalArgumentException e) {
            cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
            notificarError(response, e.getMessage());
            return "configuracion-academica/horario/horario :: content";
        }
        cargarHorario(model, direccionId, periodoId, nivelId, tipoBloqueoId);
        return "configuracion-academica/horario/horario :: content";
    }

    private void cargarPagina(Model model, Long direccionId) {
        model.addAttribute("periodos", service.listarPeriodos(direccionId));
        model.addAttribute("niveles", service.listarNiveles(direccionId));
        model.addAttribute("materias", service.listarMaterias(direccionId));
        model.addAttribute("aulas", service.listarAulas(direccionId));

    }

    private void cargarHorario(Model model, Long direccionId, Long periodoId, Long nivelId, Long tipoBloqueoId) {
        var periodos = service.listarPeriodosActivos(direccionId);
        var niveles = service.listarNivelesActivos(direccionId);
        if (periodoId == null && !periodos.isEmpty()) {
            periodoId = periodos.get(0).getId();
        }
        if (nivelId == null && !niveles.isEmpty()) {
            nivelId = niveles.get(0).getId();
        }
        var horario = service.obtenerHorario(direccionId, periodoId, nivelId);
        int totalLecciones = horario.values().stream().mapToInt(java.util.List::size).sum();
        var config = service.obtenerConfiguracion(direccionId);
        model.addAttribute("periodosActivos", periodos);
        model.addAttribute("nivelesActivos", niveles);
        model.addAttribute("periodoSeleccionado", periodoId);
        model.addAttribute("nivelSeleccionado", nivelId);
        model.addAttribute("dias", config.getDias());
        model.addAttribute("lecciones", config.getLecciones());
        model.addAttribute("franjas", config.franjas());
        model.addAttribute("recreos", config.recreos());
        model.addAttribute("almuerzos", config.almuerzos());
        model.addAttribute("horario", horario);
        model.addAttribute("totalLecciones", totalLecciones);
        model.addAttribute("tiposMateria", service.listarTiposMateriaActivos(direccionId));
        model.addAttribute("tipoBloqueoId", tipoBloqueoId);
        model.addAttribute("bloqueosSeccion", service.obtenerBloqueosSeccion(direccionId, periodoId, nivelId));
    }

    private Long direccionId(HttpSession session) {
        return (Long) session.getAttribute("SESSION_DIRECCION_ID");
    }

    private Long requerirDireccion(HttpSession session) {
        Long direccionId = direccionId(session);
        if (direccionId == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return direccionId;
    }

    private void notificarGuardado(HttpServletResponse response, String mensaje) {
        response.setHeader("HX-Trigger", "{\"academicoGuardado\":{\"mensaje\":\"" + escaparJson(mensaje) + "\"}}");
    }

    private void notificarError(HttpServletResponse response, String mensaje) {
        response.setHeader("HX-Trigger", "{\"academicoError\":{\"mensaje\":\"" + escaparJson(mensaje) + "\"}}");
    }

    private String escaparJson(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
