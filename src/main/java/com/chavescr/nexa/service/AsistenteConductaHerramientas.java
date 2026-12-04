package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.DetalleNotaConducta;
import com.chavescr.nexa.entity.PeriodoAcademico;

/** Nota de conducta de la pantalla Conducta. El docente queda limitado a sus secciones. */
@Service
public class AsistenteConductaHerramientas implements ProveedorHerramientasAsistente {

    private final NotaConductaService notaConductaService;
    private final ConfiguracionAcademicaService configuracionAcademicaService;

    public AsistenteConductaHerramientas(NotaConductaService notaConductaService,
            ConfiguracionAcademicaService configuracionAcademicaService) {
        this.notaConductaService = notaConductaService;
        this.configuracionAcademicaService = configuracionAcademicaService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(AsistenteApoyo.lectura("nota_de_conducta",
                "Nota de conducta de un estudiante en la pantalla Conducta: períodos del año, rebajas y nota. "
                        + "Solo el personal. El docente ve las secciones que esa pantalla le muestra.",
                Map.of(
                        "estudiante_id", AsistenteApoyo.prop("integer", "Id del estudiante."),
                        "periodo_id", AsistenteApoyo.prop("integer", "Período. Sin indicarlo, el vigente.")),
                List.of("estudiante_id"),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    Long estudianteId = AsistenteApoyo.numero(entrada.get("estudiante_id"));
                    if (estudianteId == null) {
                        throw new ErrorHerramienta("Falta el estudiante_id.");
                    }
                    Long periodoId = AsistenteApoyo.numero(entrada.get("periodo_id"));
                    if (periodoId == null) {
                        periodoId = configuracionAcademicaService.listarPeriodosActivos(ctx.direccionId()).stream()
                                .max(Comparator.comparing(PeriodoAcademico::getFechaInicio))
                                .map(PeriodoAcademico::getId)
                                .orElseThrow(() -> new ErrorHerramienta("No hay un período activo."));
                    }
                    DetalleNotaConducta detalle = notaConductaService.detalle(ctx.direccionId(), estudianteId,
                            periodoId, AsistenteApoyo.docenteSiNoEsDireccion(ctx));
                    List<Map<String, Object>> periodos = new ArrayList<>();
                    for (DetalleNotaConducta.Periodo periodo : detalle.getPeriodos()) {
                        List<Map<String, Object>> conceptos = new ArrayList<>();
                        for (DetalleNotaConducta.Concepto concepto : periodo.getConceptos()) {
                            conceptos.add(AsistenteApoyo.mapa("etiqueta", concepto.getEtiqueta(), "cantidad",
                                    concepto.getCantidad(), "puntos", concepto.getPuntosTexto()));
                        }
                        periodos.add(AsistenteApoyo.mapa("codigo", periodo.getCodigo(), "rango", periodo.getRango(),
                                "nota", periodo.getNota(), "actual", periodo.isActual(), "conceptos", conceptos));
                    }
                    return AsistenteApoyo.mapa("nombre", detalle.getNombre(), "periodos", periodos);
                }));
    }
}
