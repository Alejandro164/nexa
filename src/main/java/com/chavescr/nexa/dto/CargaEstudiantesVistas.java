package com.chavescr.nexa.dto;

import java.util.List;

public final class CargaEstudiantesVistas {

    private CargaEstudiantesVistas() {
    }

    public record Historial(
            List<Fila> filas,
            int pagina,
            int tamano,
            long total,
            int desde,
            int hasta,
            int totalPaginas) {
    }

    public record Fila(
            Long id,
            String fecha,
            String archivo,
            int exitosos,
            int fallidos,
            String estado,
            String estadoCodigo,
            String fechaDeshecha,
            boolean puedeDeshacer,
            boolean archivoErroresDisponible,
            String mensajeConfirmar) {
    }

    public record Detalle(
            Long id,
            String fecha,
            String fechaDeshecha,
            String archivo,
            String realizadoPor,
            int exitosos,
            int fallidos,
            String estado,
            String estadoCodigo,
            boolean puedeDeshacer,
            boolean archivoErroresDisponible,
            String nota,
            String mensajeConfirmar,
            String resumenDeshacer,
            List<Linea> estudiantes,
            List<Linea> encargados) {
    }

    public record Linea(String nombre, String cedula, String extra, String situacion) {
    }

    public record Resultado(
            Long cargaId,
            String mensaje,
            boolean error,
            boolean descargarErrores) {
    }
}
