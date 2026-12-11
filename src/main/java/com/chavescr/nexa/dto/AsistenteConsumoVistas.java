package com.chavescr.nexa.dto;

import java.util.List;

/** Vistas de lectura para la pestaña Consumo IA por institución en /configuracion (System Config). */
public final class AsistenteConsumoVistas {

    private AsistenteConsumoVistas() {
    }

    public record MesOpcion(String codigo, String etiqueta) {
    }

    public record ResumenGlobal(
            String gastoMesActualUsd,
            String mesActualEtiqueta,
            String gastoFiltradoUsd,
            String ahorroCacheFiltradoUsd,
            long institucionesConConsumo,
            long totalInstituciones,
            long totalConsultas,
            long totalLlamadasApi,
            String totalTokensTexto,
            String porcentajeCacheTexto) {
    }

    public record FilaInstitucionConsumo(
            Long institucionId,
            String nombreInstitucion,
            String subtituloInstitucion,
            int sedesConActividad,
            int totalSedes,
            long totalConsultas,
            long totalLlamadasApi,
            long usuariosActivos,
            String totalTokensTexto,
            String porcentajeCacheTexto,
            String ahorroCacheUsd,
            String costoEstimadoUsd,
            String ultimoUso,
            boolean tieneConsumo) {
    }

    public record PaginaConsumoInstituciones(
            ResumenGlobal resumen,
            List<FilaInstitucionConsumo> filas,
            List<MesOpcion> mesesDisponibles,
            long total,
            int pagina,
            int tamano,
            int totalPaginas,
            long desde,
            long hasta,
            List<Integer> paginasVisibles,
            String q,
            String campo,
            String mes,
            String actividad,
            boolean hayFiltros) {
    }

    public record DesgloseCategoria(
            String nombre,
            long consultas,
            long llamadas,
            String tokensTexto,
            String porcentajeCacheTexto,
            String costoUsd) {
    }

    public record PasoLlamada(
            String paso,
            String modelo,
            String franjaCorta,
            String cacheHitTexto,
            String cacheMissTexto,
            String salidaTexto,
            String razonamientoTexto,
            String duracionTexto,
            String costoUsd) {
    }

    public record ConsultaDetalle(
            Long id,
            String fechaHora,
            String sedeNombre,
            String usuarioNombre,
            String usuarioRol,
            String tipoEtiqueta,
            String modeloEtiqueta,
            String franjaCorta,
            int cantidadLlamadas,
            String duracionTexto,
            String totalTokensTexto,
            String porcentajeCacheTexto,
            String costoUsd,
            String estadoCodigo,
            String estadoEtiqueta,
            List<String> herramientas,
            String extractoConsulta,
            List<PasoLlamada> pasos) {
    }

    public record DetalleInstitucionConsumo(
            Long institucionId,
            String nombreInstitucion,
            String subtituloInstitucion,
            String periodoEtiqueta,
            String mesFiltro,
            String costoEstimadoUsd,
            String ahorroCacheUsd,
            String porcentajeCacheTexto,
            long totalConsultas,
            long totalLlamadasApi,
            long usuariosActivos,
            String duracionPromedioTexto,
            String totalTokensTexto,
            String entradaHitTexto,
            String entradaMissTexto,
            String salidaTexto,
            String razonamientoTexto,
            boolean tieneRazonamiento,
            String costoEntradaHitUsd,
            String costoEntradaMissUsd,
            String costoSalidaUsd,
            List<DesgloseCategoria> porSede,
            List<DesgloseCategoria> porTipo,
            List<ConsultaDetalle> consultasRecientes,
            long totalConsultasMostradas) {
    }
}
