package com.chavescr.nexa.dto;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

import com.chavescr.nexa.entity.ReunionAgenda.Modalidad;

public record FormularioReunion(Long id, Long revision, Long estudianteId, Long personaId,
        @DateTimeFormat(iso = ISO.DATE) LocalDate fecha,
        @DateTimeFormat(iso = ISO.TIME) LocalTime horaInicio,
        @DateTimeFormat(iso = ISO.TIME) LocalTime horaFin,
        Modalidad modalidad, String lugar, String enlace, String motivo) {}
