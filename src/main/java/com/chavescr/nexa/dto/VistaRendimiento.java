package com.chavescr.nexa.dto;

import java.util.List;

/** Vistas de solo lectura para el módulo Rendimiento Académico (estudiantes, padres y administración). */
public final class VistaRendimiento {

    private VistaRendimiento() {
    }

    /** Selector de estudiante en la parte superior del sidebar (visible solo si hay más de un estudiante). */
    public record MenuEstudiante(boolean visible, OpcionEstudiante actual, List<OpcionEstudiante> opciones) {
    }

    public record OpcionEstudiante(Long id, String nombre, String iniciales, String seccion, boolean actual) {
    }

    public record EstudianteHeader(Long id, String nombre, String iniciales, String cedula, String seccion) {
    }

    public record PeriodoItem(Long id, String codigo, boolean actual) {
    }

    public record Conducta(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            String notaTexto,
            int nota,
            int base,
            int rebajas,
            String tramoNombre,
            String tramoTono,
            List<NotasConductaDetalle.Linea> lineas,
            List<NotasConductaDetalle.Registro> registros,
            String aviso) {
    }

    public record Notas(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            VistaEscala escala,
            boolean conAsistencia,
            String promedioTexto,
            String promedioTono,
            int totalMaterias,
            int aprobadas,
            int enRiesgo,
            List<NotasDesgloseFila> filas,
            String aviso) {
    }

    public record FilaAsistencia(
            String fecha,
            String materia,
            int numeroLeccion,
            String estado,
            String estadoClase,
            String observacion,
            String docente) {
    }

    public record Asistencia(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            int totalLecciones,
            int presentes,
            int ausencias,
            int tardias,
            List<FilaAsistencia> registros,
            String aviso) {
    }

    public record Llamadas(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            int total,
            int pendientes,
            int enProceso,
            int resueltas,
            List<NotasLlamadaDetalle> registros,
            String aviso) {
    }

    public record Boletas(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            int total,
            int puntos,
            int pendientes,
            int resueltas,
            List<NotasBoletaDetalle> registros,
            String aviso) {
    }

    public record FilaApelacion(
            String fecha,
            String tipo,
            String tipoClase,
            String motivo,
            int puntos,
            String descripcion,
            String docente,
            String estado,
            String estadoClase) {
    }

    public record Apelaciones(
            EstudianteHeader estudiante,
            List<PeriodoItem> periodos,
            Long periodoId,
            int total,
            int boletas,
            int llamadas,
            int puntosEnRevision,
            List<FilaApelacion> registros,
            String aviso) {
    }
}
