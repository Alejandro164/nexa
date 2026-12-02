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

    private static final int MAX_LECCIONES = 80;

    private final HorarioConsultaService horarioConsultaService;

    public AsistenteHorarioHerramientas(HorarioConsultaService horarioConsultaService) {
        this.horarioConsultaService = horarioConsultaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(AsistenteApoyo.lectura("horario_de_la_semana",
                "Horario de toda la semana: día, lección, hora, materia, si es especial, sección, docente y aula. "
                        + "Administración y dirección pueden consultar por materia, solo_materias_especiales, sección, "
                        + "o por docente/estudiante indicando persona_id. El docente ve el suyo; la familia, el del estudiante.",
                Map.of(
                        "seccion", AsistenteApoyo.prop("string", "Sección, por ejemplo 1-A o 8-2. Solo dirección."),
                        "materia", AsistenteApoyo.prop("string", "Nombre o parte del nombre de la materia, por ejemplo Contabilidad o Hogar."),
                        "solo_materias_especiales", AsistenteApoyo.prop("boolean", "true para devolver solo lecciones de materias especiales."),
                        "vista", AsistenteApoyo.prop("string", "docentes o estudiantes (junto con persona_id). Solo dirección."),
                        "persona_id", AsistenteApoyo.prop("integer", "Id del docente o estudiante específico a consultar."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Id del período. Sin indicarlo, el vigente.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    String seccion = AsistenteApoyo.texto(entrada.get("seccion"));
                    String materia = AsistenteApoyo.texto(entrada.get("materia"));
                    boolean soloEspeciales = esVerdadero(entrada.get("solo_materias_especiales"));
                    Long personaId = AsistenteApoyo.numero(entrada.get("persona_id"));
                    Long periodoId = AsistenteApoyo.numero(entrada.get("periodo_id"));
                    String vista = AsistenteApoyo.texto(entrada.get("vista"));

                    ConsultaHorario consulta;
                    if (ctx.esGestionEscolar() && personaId == null
                            && (seccion != null || materia != null || soloEspeciales || vista == null)) {
                        consulta = horarioConsultaService.consultarDireccionFiltrado(ctx.direccionId(), ctx.roles(),
                                periodoId, seccion, materia, soloEspeciales);
                    } else {
                        consulta = horarioConsultaService.consultar(ctx.direccionId(), ctx.usuarioId(),
                                ctx.roles(), vista, periodoId, personaId);
                    }

                    String materiaNorm = materia == null ? null : AsistenteApoyo.normalizar(materia);
                    List<Map<String, Object>> celdas = new ArrayList<>();
                    if (consulta.getHorario() != null) {
                        consulta.getHorario().forEach((dia, lecciones) -> {
                            for (HorarioLeccion leccion : lecciones) {
                                if (celdas.size() >= MAX_LECCIONES) {
                                    break;
                                }
                                if (soloEspeciales && (leccion.getMateria() == null
                                        || !Boolean.TRUE.equals(leccion.getMateria().getEspecial()))) {
                                    continue;
                                }
                                if (materiaNorm != null && (leccion.getMateria() == null
                                        || leccion.getMateria().getNombre() == null
                                        || !AsistenteApoyo.normalizar(leccion.getMateria().getNombre()).contains(materiaNorm))) {
                                    continue;
                                }
                                Jornada.FranjaHoraria franja = consulta.getFranjas() == null ? null
                                        : consulta.getFranjas().get(leccion.getNumeroLeccion());
                                celdas.add(AsistenteApoyo.mapa(
                                        "dia", dia,
                                        "leccion", leccion.getNumeroLeccion(),
                                        "inicio", franja == null ? null : franja.getInicio(),
                                        "fin", franja == null ? null : franja.getFin(),
                                        "materia", leccion.getMateria() == null ? "" : leccion.getMateria().getNombre(),
                                        "especial", leccion.getMateria() != null && Boolean.TRUE.equals(leccion.getMateria().getEspecial()),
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

    private static boolean esVerdadero(Object valor) {
        if (valor == null) {
            return false;
        }
        return Boolean.TRUE.equals(valor) || "true".equalsIgnoreCase(valor.toString().trim());
    }
}
