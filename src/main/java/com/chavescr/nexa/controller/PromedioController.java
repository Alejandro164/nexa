package com.chavescr.nexa.controller;

import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.chavescr.nexa.dto.FilaPromedio;
import com.chavescr.nexa.dto.PestanaRubro;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.service.AlcanceDocenteService;
import com.chavescr.nexa.service.ComponenteEvaluacionService;
import com.chavescr.nexa.service.EnvioNotasDocenteService;
import com.chavescr.nexa.service.EscalaNotasService;
import com.chavescr.nexa.service.GestionAcademicaService;
import com.chavescr.nexa.service.PromedioService;
import com.chavescr.nexa.service.RebajaConductaService;
import com.chavescr.nexa.service.TipoComponenteService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/gestion-academica/promedio")
public class PromedioController {

    private final PromedioService service;
    private final AlcanceDocenteService alcanceDocenteService;
    private final EnvioNotasDocenteService envioNotasDocenteService;
    private final TipoComponenteService tipoComponenteService;
    private final EscalaNotasService escalaNotasService;
    private final RebajaConductaService rebajaConductaService;
    private final ComponenteEvaluacionService componenteEvaluacionService;
    private final GestionAcademicaService gestionAcademicaService;

    public PromedioController(PromedioService service, AlcanceDocenteService alcanceDocenteService,
            EnvioNotasDocenteService envioNotasDocenteService, TipoComponenteService tipoComponenteService,
            EscalaNotasService escalaNotasService, RebajaConductaService rebajaConductaService,
            ComponenteEvaluacionService componenteEvaluacionService,
            GestionAcademicaService gestionAcademicaService) {
        this.service = service;
        this.alcanceDocenteService = alcanceDocenteService;
        this.envioNotasDocenteService = envioNotasDocenteService;
        this.tipoComponenteService = tipoComponenteService;
        this.escalaNotasService = escalaNotasService;
        this.rebajaConductaService = rebajaConductaService;
        this.componenteEvaluacionService = componenteEvaluacionService;
        this.gestionAcademicaService = gestionAcademicaService;
    }

    @GetMapping
    public String promedio(@RequestParam(required = false) Long nivelId,
            @RequestParam(required = false) Long materiaId, Model model, HttpSession session,
            HttpServletRequest request) {
        Long direccionId = requerirDireccion(session);
        Long docenteId = docenteIdSiAplica(request, session);
        var niveles = alcanceDocenteService.nivelesVisibles(direccionId, docenteId);
        var materias = alcanceDocenteService.materiasVisibles(direccionId, docenteId);
        if (nivelId == null && !niveles.isEmpty()) {
            nivelId = niveles.get(0).getId();
        }
        if (materiaId == null && !materias.isEmpty()) {
            materiaId = materias.get(0).getId();
        }
        // Solo las columnas de los rubros que califica el componente de la materia (los de 0% no tienen pestaña
        // y tampoco cuentan en el promedio final).
        var claves = gestionAcademicaService.pestanas(direccionId, materiaId).stream()
                .map(PestanaRubro::getClave)
                .collect(Collectors.toSet());
        var tipos = tipoComponenteService.listarActivos(direccionId).stream()
                .filter(tipo -> tipo.getClave() != null && claves.contains(tipo.getClave()))
                .toList();
        boolean conAsistencia = rebajaConductaService.asistenciaRebajaComponente(direccionId);
        List<FilaPromedio> filas = nivelId != null && materiaId != null
                ? service.calcularPromedio(direccionId, nivelId, materiaId, tipos, docenteId)
                : List.of();
        List<Double> promedios = filas.stream()
                .map(FilaPromedio::getPromedioFinal)
                .filter(p -> p != null)
                .toList();
        double promedioGrupo = promedios.stream().mapToDouble(Double::doubleValue).average().orElse(0);

        PeriodoAcademico periodoActual = service.periodoActual(direccionId);
        boolean notasEnviadas = docenteId != null && periodoActual != null && nivelId != null && materiaId != null
                && envioNotasDocenteService.estaEnviado(direccionId, periodoActual.getId(), docenteId, materiaId, nivelId);

        model.addAttribute("niveles", niveles);
        model.addAttribute("materias", materias);
        model.addAttribute("nivelId", nivelId);
        model.addAttribute("materiaId", materiaId);
        model.addAttribute("tiposComponente", tipos);
        model.addAttribute("nombresRubros", componenteEvaluacionService.nombresDeMateria(direccionId, materiaId));
        model.addAttribute("conAsistencia", conAsistencia);
        model.addAttribute("columnasPromedio", tipos.size() + (conAsistencia ? 3 : 2));
        model.addAttribute("filas", filas);
        model.addAttribute("estudiantesEvaluados", promedios.size());
        model.addAttribute("promedioGrupo", Math.round(promedioGrupo * 10) / 10.0);
        model.addAttribute("notaMasAlta", promedios.stream().mapToDouble(Double::doubleValue).max().orElse(0));
        model.addAttribute("notaMasBaja", promedios.stream().mapToDouble(Double::doubleValue).min().orElse(0));
        model.addAttribute("esDocente", docenteId != null);
        model.addAttribute("notasEnviadas", notasEnviadas);
        model.addAttribute("escala", escalaNotasService.vistaDeNivel(direccionId, nivelId));
        return "gestion-academica/promedio/promedio :: content";
    }

    @PostMapping("/enviar")
    public String enviarNotas(@RequestParam Long nivelId, @RequestParam Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        Long docenteId = docenteIdSiAplica(request, session);
        if (docenteId == null) {
            throw new IllegalArgumentException("Solo un docente puede enviar sus notas");
        }
        PeriodoAcademico periodoActual = service.periodoActual(direccionId);
        if (periodoActual == null) {
            throw new IllegalArgumentException("No hay un período activo");
        }
        envioNotasDocenteService.enviar(direccionId, periodoActual.getId(), docenteId, materiaId, nivelId);
        notificarGuardado(response, "Notas enviadas correctamente");
        return promedio(nivelId, materiaId, model, session, request);
    }

    @PostMapping("/enviar/deshacer")
    public String deshacerEnvioNotas(@RequestParam Long nivelId, @RequestParam Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        Long docenteId = docenteIdSiAplica(request, session);
        if (docenteId == null) {
            throw new IllegalArgumentException("Solo un docente puede deshacer su envío");
        }
        PeriodoAcademico periodoActual = service.periodoActual(direccionId);
        if (periodoActual != null) {
            envioNotasDocenteService.deshacer(direccionId, periodoActual.getId(), docenteId, materiaId, nivelId);
        }
        notificarGuardado(response, "Envío de notas deshecho");
        return promedio(nivelId, materiaId, model, session, request);
    }

    private void notificarGuardado(HttpServletResponse response, String mensaje) {
        response.setHeader("HX-Trigger", "{\"academicoGuardado\":{\"mensaje\":\"" + mensaje + "\"}}");
    }

    private Long requerirDireccion(HttpSession session) {
        Long id = (Long) session.getAttribute("SESSION_DIRECCION_ID");
        if (id == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }

    private Long docenteIdSiAplica(HttpServletRequest request, HttpSession session) {
        boolean soloDocente = request.isUserInRole("ROLE_DOCENTE")
                && !request.isUserInRole("ROLE_ADMIN")
                && !request.isUserInRole("ROLE_DIRECTOR");
        return soloDocente ? (Long) session.getAttribute("SESSION_USUARIO_ID") : null;
    }
}
