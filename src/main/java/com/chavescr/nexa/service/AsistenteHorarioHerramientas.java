package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ConsultaHorario;
import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.entity.HorarioLeccion;
import com.chavescr.nexa.entity.Jornada;

/** Semana completa del horario, con el mismo corte que HorarioConsultaService. */
@Service
public class AsistenteHorarioHerramientas implements ProveedorHerramientasAsistente {

    private final HorarioConsultaService horarioConsultaService;

    public AsistenteHorarioHerramientas(HorarioConsultaService horarioConsultaService) {
        this.horarioConsultaService = horarioConsultaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(AsistenteApoyo.lectura("horario_de_la_semana",
                "Horario de toda la semana: día, lección, hora, materia, sección, docente y aula. "
                        + "La dirección puede pedir la vista de docentes o de un estudiante. "
                        + "El docente ve el suyo. La familia, el del estudiante.",
                Map.of(
                        "vista", AsistenteApoyo.prop("string", "docentes o estudiantes. Solo dirección."),
                        "persona_id", AsistenteApoyo.prop("integer", "Docente o estudiante a consultar. Solo dirección o familia.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    ConsultaHorario consulta = horarioConsultaService.consultar(ctx.direccionId(), ctx.usuarioId(),
                            ctx.roles(), AsistenteApoyo.texto(entrada.get("vista")), null,
                            AsistenteApoyo.numero(entrada.get("persona_id")));
                    List<Map<String, Object>> celdas = new ArrayList<>();
                    if (consulta.getHorario() != null) {
                        consulta.getHorario().forEach((dia, lecciones) -> {
                            for (HorarioLeccion leccion : lecciones) {
                                Jornada.FranjaHoraria franja = consulta.getFranjas() == null ? null
                                        : consulta.getFranjas().get(leccion.getNumeroLeccion());
                                celdas.add(AsistenteApoyo.mapa(
                                        "dia", dia,
                                        "leccion", leccion.getNumeroLeccion(),
                                        "inicio", franja == null ? null : franja.getInicio(),
                                        "fin", franja == null ? null : franja.getFin(),
                                        "materia", leccion.getMateria() == null ? "" : leccion.getMateria().getNombre(),
                                        "seccion", leccion.getNivel() == null ? "" : AsistenteApoyo.seccionDe(leccion.getNivel()),
                                        "docente", leccion.getDocente() == null ? "" : leccion.getDocente().getNombre(),
                                        "aula", leccion.getAula() == null ? "" : leccion.getAula().getNombre()));
                            }
                        });
                    }
                    return AsistenteApoyo.mapa(
                            "titular", consulta.getTitular(),
                            "detalle", consulta.getDetalle(),
                            "mensaje", consulta.getMensaje(),
                            "periodo", consulta.getPeriodo() == null ? null : consulta.getPeriodo().getCodigo(),
                            "lecciones", celdas);
                }));
    }
}
