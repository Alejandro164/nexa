package com.chavescr.nexa.dto;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

import com.chavescr.nexa.entity.PlanTrabajo.EstadoPlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo.EstadoTarea;

public record FormularioPlanTrabajo(Long id, String nombre, String descripcion,
        @DateTimeFormat(iso = ISO.DATE) LocalDate fechaInicio,
        @DateTimeFormat(iso = ISO.DATE) LocalDate fechaFin,
        EstadoPlanTrabajo estado, List<Long> miembroIds, List<Tarea> tareas, List<Long> eliminarIds) {

    public record Tarea(Long id, String titulo, String descripcion, EstadoTarea estado,
            Long responsableId, EstadoTarea estadoInicial) {}
}
