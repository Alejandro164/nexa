package com.chavescr.nexa.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.AsistenteConsumoVistas.ConsultaDetalle;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.DesgloseCategoria;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.DetalleInstitucionConsumo;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.FilaInstitucionConsumo;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.MesOpcion;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.PaginaConsumoInstituciones;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.PasoLlamada;
import com.chavescr.nexa.dto.AsistenteConsumoVistas.ResumenGlobal;
import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.entity.AsistenteConsumo;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Institucion;
import com.chavescr.nexa.repository.AsistenteConsumoRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.InstitucionRepository;
import com.chavescr.nexa.service.AsistenteTarifaDeepSeek.CalculoCosto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Registra y consulta el consumo estimado del Chat Asistente (DeepSeek) agrupado por institución
 * para el panel de System Config ({@code /configuracion?tab=consumo-ia}).
 */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class AsistenteConsumoService {

    public static final String TIPO_CONSULTA = "CONSULTA";
    public static final String TIPO_GUIA = "GUIA";
    public static final String TIPO_SALUDO = "SALUDO";
    public static final String TIPO_RESUMEN_DIA = "RESUMEN_DIA";
    public static final String TIPO_FUERA_AMBITO = "FUERA_AMBITO";
    public static final String TIPO_ACCION = "ACCION";
    public static final String TIPO_OTRO = "OTRO";

    public static final String ESTADO_COMPLETADA = "COMPLETADA";
    public static final String ESTADO_ERROR_API = "ERROR_API";

    /** Identificador sintético para registros históricos cuya dirección no tuviera institución asociada. */
    public static final long SIN_INSTITUCION_ID = 0L;

    private static final Logger log = LoggerFactory.getLogger(AsistenteConsumoService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Locale ES_CR = Locale.forLanguageTag("es-CR");
    private static final DateTimeFormatter FORMATO_MES = DateTimeFormatter.ofPattern("MMMM yyyy", ES_CR);
    private static final int TAMANO_DEFECTO = 10;
    private static final int MAX_EXTRACTO = 220;
    private static final int MAX_CONSULTAS_DETALLE = 40;

    private final AsistenteConsumoRepository consumoRepository;
    private final DireccionRepository direccionRepository;
    private final InstitucionRepository institucionRepository;

    public AsistenteConsumoService(AsistenteConsumoRepository consumoRepository,
            DireccionRepository direccionRepository,
            InstitucionRepository institucionRepository) {
        this.consumoRepository = consumoRepository;
        this.direccionRepository = direccionRepository;
        this.institucionRepository = institucionRepository;
    }

    /** Métrica individual de una llamada HTTP a DeepSeek durante una consulta. */
    public record LlamadaMedida(
            String paso,
            String modelo,
            Instant instanteUtc,
            long cacheHit,
            long cacheMiss,
            long completionTokens,
            long reasoningTokens,
            long totalTokens,
            long duracionMs) {
    }

    /**
     * Persiste el consumo acumulado de una interacción completa (clasificador + herramientas + respuesta,
     * o resumen diario).
     */
    @Transactional(rollbackFor = Exception.class)
    public void registrar(ContextoAsistente ctx, String tipoOperacion, String estado,
            String extractoConsulta, List<String> herramientas, List<LlamadaMedida> llamadas) {
        if (ctx == null || ctx.direccionId() == null || llamadas == null || llamadas.isEmpty()) {
            return;
        }
        Long direccionId = ctx.direccionId();
        Direccion dir = direccionRepository.findById(direccionId).orElse(null);
        Long institucionId = (dir != null && dir.getInstitucion() != null) ? dir.getInstitucion().getId() : null;
        String direccionNombre = dir != null ? dir.getPresentacion() : ctx.direccionNombre();

        long sumHit = 0L;
        long sumMiss = 0L;
        long sumOut = 0L;
        long sumReason = 0L;
        long sumTotal = 0L;
        long sumDuracion = 0L;
        BigDecimal sumCostoHit = BigDecimal.ZERO;
        BigDecimal sumCostoMiss = BigDecimal.ZERO;
        BigDecimal sumCostoSalida = BigDecimal.ZERO;
        BigDecimal sumCostoTotal = BigDecimal.ZERO;
        BigDecimal sumAhorro = BigDecimal.ZERO;
        Set<String> franjas = new LinkedHashSet<>();
        String modeloPrincipal = null;
        List<Map<String, Object>> detallePasos = new ArrayList<>(llamadas.size());

        for (LlamadaMedida llamada : llamadas) {
            if (llamada == null) {
                continue;
            }
            String modelo = (llamada.modelo() == null || llamada.modelo().isBlank())
                    ? "deepseek-flash" : llamada.modelo().trim();
            modeloPrincipal = modelo;
            CalculoCosto calc = AsistenteTarifaDeepSeek.calcular(
                    modelo, llamada.instanteUtc(), llamada.cacheHit(), llamada.cacheMiss(), llamada.completionTokens());

            long hit = Math.max(0L, llamada.cacheHit());
            long miss = Math.max(0L, llamada.cacheMiss());
            long out = Math.max(0L, llamada.completionTokens());
            long reason = Math.max(0L, llamada.reasoningTokens());
            long total = llamada.totalTokens() > 0 ? llamada.totalTokens() : (hit + miss + out);
            long duracion = Math.max(0L, llamada.duracionMs());

            sumHit += hit;
            sumMiss += miss;
            sumOut += out;
            sumReason += reason;
            sumTotal += total;
            sumDuracion += duracion;
            sumCostoHit = sumCostoHit.add(calc.costoEntradaHitUsd());
            sumCostoMiss = sumCostoMiss.add(calc.costoEntradaMissUsd());
            sumCostoSalida = sumCostoSalida.add(calc.costoSalidaUsd());
            sumCostoTotal = sumCostoTotal.add(calc.costoTotalUsd());
            sumAhorro = sumAhorro.add(calc.ahorroCacheUsd());
            franjas.add(calc.franja());

            Map<String, Object> paso = new LinkedHashMap<>();
            paso.put("paso", llamada.paso() == null ? "Llamada" : llamada.paso());
            paso.put("modelo", modelo);
            paso.put("franja", calc.franja());
            paso.put("cacheHit", hit);
            paso.put("cacheMiss", miss);
            paso.put("output", out);
            paso.put("reasoning", reason);
            paso.put("duracionMs", duracion);
            paso.put("costoUsd", calc.costoTotalUsd().toPlainString());
            paso.put("tarifaHit", calc.tarifa().entradaHitPorMillon().toPlainString());
            paso.put("tarifaMiss", calc.tarifa().entradaMissPorMillon().toPlainString());
            paso.put("tarifaSalida", calc.tarifa().salidaPorMillon().toPlainString());
            detallePasos.add(paso);
        }

        if (detallePasos.isEmpty()) {
            return;
        }

        String franjaGlobal = franjas.size() > 1
                ? AsistenteTarifaDeepSeek.FRANJA_MIXTA
                : franjas.iterator().next();

        AsistenteConsumo entidad = new AsistenteConsumo();
        entidad.setInstitucionId(institucionId);
        entidad.setDireccionId(direccionId);
        entidad.setDireccionNombre(recortar(direccionNombre, 300));
        entidad.setUsuarioId(ctx.usuarioId());
        entidad.setUsuarioNombre(recortar(ctx.nombre(), 150));
        entidad.setUsuarioRol(recortar(ctx.rolesLegibles(), 100));
        entidad.setModelo(recortar(modeloPrincipal, 80));
        entidad.setTipoOperacion(normalizarTipo(tipoOperacion));
        entidad.setEstado(ESTADO_ERROR_API.equals(estado) ? ESTADO_ERROR_API : ESTADO_COMPLETADA);
        entidad.setFranjaTarifa(franjaGlobal);
        entidad.setCantidadLlamadas(detallePasos.size());
        entidad.setPromptCacheHitTokens(sumHit);
        entidad.setPromptCacheMissTokens(sumMiss);
        entidad.setCompletionTokens(sumOut);
        entidad.setReasoningTokens(sumReason);
        entidad.setTotalTokens(sumTotal);
        entidad.setCostoEntradaHitUsd(sumCostoHit.setScale(8, RoundingMode.HALF_UP));
        entidad.setCostoEntradaMissUsd(sumCostoMiss.setScale(8, RoundingMode.HALF_UP));
        entidad.setCostoSalidaUsd(sumCostoSalida.setScale(8, RoundingMode.HALF_UP));
        entidad.setCostoEstimadoUsd(sumCostoTotal.setScale(8, RoundingMode.HALF_UP));
        entidad.setAhorroCacheUsd(sumAhorro.setScale(8, RoundingMode.HALF_UP));
        entidad.setDuracionMs(sumDuracion);
        entidad.setHerramientas(serializarHerramientas(herramientas));
        entidad.setExtractoConsulta(recortarLimpio(extractoConsulta, MAX_EXTRACTO));
        entidad.setDetalleLlamadasJson(serializarPasos(detallePasos));
        entidad.setCreadoEn(LocalDateTime.now(DashboardService.ZONA));

        consumoRepository.save(entidad);
    }

    /**
     * Lista paginada del consumo estimado agrupado por institución (todas las instituciones
     * del sistema) con filtros por texto, mes y actividad.
     */
    public PaginaConsumoInstituciones listarPorInstitucion(String q, String campo, String mes, String actividad,
            int pagina, int tamano) {
        List<Institucion> instituciones = institucionRepository.findAllConDirecciones();
        List<AsistenteConsumo> todosConsumos = consumoRepository.findAllByOrderByCreadoEnDescIdDesc();

        YearMonth mesActual = YearMonth.now(DashboardService.ZONA);
        BigDecimal gastoMesActualGlobal = BigDecimal.ZERO;
        TreeSet<YearMonth> mesesSet = new TreeSet<>((a, b) -> b.compareTo(a));
        for (AsistenteConsumo c : todosConsumos) {
            if (c.getCreadoEn() != null) {
                YearMonth ym = YearMonth.from(c.getCreadoEn());
                mesesSet.add(ym);
                if (ym.equals(mesActual) && c.getCostoEstimadoUsd() != null) {
                    gastoMesActualGlobal = gastoMesActualGlobal.add(c.getCostoEstimadoUsd());
                }
            }
        }
        List<MesOpcion> mesesDisponibles = mesesSet.stream()
                .map(ym -> new MesOpcion(ym.toString(), capitalizar(ym.format(FORMATO_MES))))
                .toList();

        YearMonth mesFiltro = parsearMes(mes);
        String qLimpio = q == null ? "" : q.trim();
        String qNorm = normalizarTexto(qLimpio);
        String campoNorm = normalizarCampo(campo);
        String actividadNorm = normalizarActividad(actividad);

        // Agrupar consumos filtrados por mes -> institucionId (o 0L si no tiene institución)
        Map<Long, List<AsistenteConsumo>> porInstitucion = new HashMap<>();
        for (AsistenteConsumo c : todosConsumos) {
            if (mesFiltro != null && (c.getCreadoEn() == null || !YearMonth.from(c.getCreadoEn()).equals(mesFiltro))) {
                continue;
            }
            long key = c.getInstitucionId() != null ? c.getInstitucionId() : SIN_INSTITUCION_ID;
            porInstitucion.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }

        List<AcumuladoInstitucion> acumulados = new ArrayList<>();
        Set<Long> idsInstitucionesConocidas = new HashSet<>();
        for (Institucion inst : instituciones) {
            idsInstitucionesConocidas.add(inst.getId());
            List<AsistenteConsumo> lista = porInstitucion.getOrDefault(inst.getId(), List.of());
            acumulados.add(construirAcumulado(inst.getId(), inst.getNombre(), subtituloInstitucion(inst),
                    inst.getCedula(), inst.getUbicacionResumen(),
                    inst.getDirecciones() == null ? 0 : inst.getDirecciones().size(), lista));
        }

        // Si existen consumos sin institución o de una institución removida, incluirlos para que nada se pierda
        for (Map.Entry<Long, List<AsistenteConsumo>> entry : porInstitucion.entrySet()) {
            Long instId = entry.getKey();
            if (idsInstitucionesConocidas.contains(instId)) {
                continue;
            }
            List<AsistenteConsumo> lista = entry.getValue();
            String nombre = instId == SIN_INSTITUCION_ID ? "Sin institución asignada" : "Institución #" + instId;
            acumulados.add(construirAcumulado(instId, nombre, "Direcciones independientes", null, null, 0, lista));
        }

        // Ordenar por mayor costo estimado primero, luego consultas y nombre
        acumulados.sort(Comparator
                .comparing((AcumuladoInstitucion a) -> a.costoUsd).reversed()
                .thenComparing(Comparator.comparingLong((AcumuladoInstitucion a) -> a.consultas).reversed())
                .thenComparing(a -> normalizarTexto(a.nombre)));

        // Aplicar filtro de búsqueda y actividad
        List<AcumuladoInstitucion> filtrados = new ArrayList<>();
        BigDecimal gastoFiltrado = BigDecimal.ZERO;
        BigDecimal ahorroFiltrado = BigDecimal.ZERO;
        long conConsumo = 0L;
        long totalConsultas = 0L;
        long totalLlamadas = 0L;
        long totalTokens = 0L;
        long totalHit = 0L;
        long totalEntrada = 0L;

        for (AcumuladoInstitucion a : acumulados) {
            if ("CON_CONSUMO".equals(actividadNorm) && a.consultas == 0) {
                continue;
            }
            if ("SIN_CONSUMO".equals(actividadNorm) && a.consultas > 0) {
                continue;
            }
            if (!qNorm.isEmpty() && !coincideInstitucion(a, qNorm, campoNorm)) {
                continue;
            }
            filtrados.add(a);
            gastoFiltrado = gastoFiltrado.add(a.costoUsd);
            ahorroFiltrado = ahorroFiltrado.add(a.ahorroUsd);
            if (a.consultas > 0) {
                conConsumo++;
            }
            totalConsultas += a.consultas;
            totalLlamadas += a.llamadas;
            totalTokens += a.totalTokens;
            totalHit += a.hitTokens;
            totalEntrada += (a.hitTokens + a.missTokens);
        }

        int tamanoSeguro = (tamano == 25 || tamano == 50) ? tamano : TAMANO_DEFECTO;
        long total = filtrados.size();
        int totalPaginas = total == 0 ? 1 : (int) Math.ceil((double) total / tamanoSeguro);
        int paginaSegura = Math.max(1, Math.min(pagina, totalPaginas));
        int inicio = (paginaSegura - 1) * tamanoSeguro;
        int fin = (int) Math.min(total, (long) inicio + tamanoSeguro);

        List<FilaInstitucionConsumo> filas = new ArrayList<>(Math.max(0, fin - inicio));
        for (int i = inicio; i < fin; i++) {
            filas.add(aFilaInstitucion(filtrados.get(i)));
        }

        long desde = total == 0 ? 0 : inicio + 1L;
        long hasta = fin;
        boolean hayFiltros = !qLimpio.isEmpty() || !"todas".equals(campoNorm)
                || mesFiltro != null || !"TODAS".equals(actividadNorm);

        ResumenGlobal resumen = new ResumenGlobal(
                formatearUsdResumen(gastoMesActualGlobal),
                capitalizar(mesActual.format(FORMATO_MES)),
                formatearUsdResumen(gastoFiltrado),
                formatearUsdResumen(ahorroFiltrado),
                conConsumo,
                total,
                totalConsultas,
                totalLlamadas,
                formatearEntero(totalTokens),
                formatearPorcentaje(totalHit, totalEntrada));

        return new PaginaConsumoInstituciones(
                resumen,
                filas,
                mesesDisponibles,
                total,
                paginaSegura,
                tamanoSeguro,
                totalPaginas,
                desde,
                hasta,
                paginasVisibles(paginaSegura, totalPaginas),
                qLimpio,
                campoNorm,
                mesFiltro == null ? "" : mesFiltro.toString(),
                actividadNorm,
                hayFiltros);
    }

    /** Obtiene el detalle profundo de consumo de una institución para el modal de ojo de detalle. */
    public DetalleInstitucionConsumo detalleInstitucion(Long institucionId, String mes) {
        if (institucionId == null) {
            throw new IllegalArgumentException("Institución no válida.");
        }
        String nombreInst;
        String subtituloInst;
        List<AsistenteConsumo> todos;
        if (institucionId == SIN_INSTITUCION_ID) {
            nombreInst = "Sin institución asignada";
            subtituloInst = "Direcciones sin institución vinculada";
            todos = consumoRepository.findByInstitucionIdIsNullOrderByCreadoEnDescIdDesc();
        } else {
            Institucion inst = institucionRepository.findById(institucionId)
                    .orElseThrow(() -> new IllegalArgumentException("No se encontró la institución solicitada."));
            nombreInst = inst.getNombre();
            subtituloInst = subtituloInstitucion(inst);
            todos = consumoRepository.findByInstitucionIdOrderByCreadoEnDescIdDesc(institucionId);
        }

        YearMonth mesFiltro = parsearMes(mes);
        List<AsistenteConsumo> lista = new ArrayList<>();
        for (AsistenteConsumo c : todos) {
            if (mesFiltro != null && (c.getCreadoEn() == null || !YearMonth.from(c.getCreadoEn()).equals(mesFiltro))) {
                continue;
            }
            lista.add(c);
        }

        long sumHit = 0L;
        long sumMiss = 0L;
        long sumOut = 0L;
        long sumReason = 0L;
        long sumTotal = 0L;
        long sumLlamadas = 0L;
        long sumDuracion = 0L;
        BigDecimal sumCostoHit = BigDecimal.ZERO;
        BigDecimal sumCostoMiss = BigDecimal.ZERO;
        BigDecimal sumCostoOut = BigDecimal.ZERO;
        BigDecimal sumCostoTotal = BigDecimal.ZERO;
        BigDecimal sumAhorro = BigDecimal.ZERO;
        Set<Long> usuarios = new HashSet<>();

        Map<String, AcumuladorCategoria> porSedeMap = new LinkedHashMap<>();
        Map<String, AcumuladorCategoria> porTipoMap = new LinkedHashMap<>();
        List<ConsultaDetalle> consultasRecientes = new ArrayList<>();

        for (AsistenteConsumo c : lista) {
            long hit = valorLargo(c.getPromptCacheHitTokens());
            long miss = valorLargo(c.getPromptCacheMissTokens());
            long out = valorLargo(c.getCompletionTokens());
            long reason = valorLargo(c.getReasoningTokens());
            long total = valorLargo(c.getTotalTokens());
            int llamadas = c.getCantidadLlamadas() == null ? 0 : c.getCantidadLlamadas();
            BigDecimal costo = c.getCostoEstimadoUsd() == null ? BigDecimal.ZERO : c.getCostoEstimadoUsd();

            sumHit += hit;
            sumMiss += miss;
            sumOut += out;
            sumReason += reason;
            sumTotal += total;
            sumLlamadas += llamadas;
            sumDuracion += valorLargo(c.getDuracionMs());
            sumCostoHit = sumCostoHit.add(c.getCostoEntradaHitUsd() == null ? BigDecimal.ZERO : c.getCostoEntradaHitUsd());
            sumCostoMiss = sumCostoMiss.add(c.getCostoEntradaMissUsd() == null ? BigDecimal.ZERO : c.getCostoEntradaMissUsd());
            sumCostoOut = sumCostoOut.add(c.getCostoSalidaUsd() == null ? BigDecimal.ZERO : c.getCostoSalidaUsd());
            sumCostoTotal = sumCostoTotal.add(costo);
            sumAhorro = sumAhorro.add(c.getAhorroCacheUsd() == null ? BigDecimal.ZERO : c.getAhorroCacheUsd());
            if (c.getUsuarioId() != null) {
                usuarios.add(c.getUsuarioId());
            }

            String sedeKey = textoO(c.getDireccionNombre(), "Sede #" + c.getDireccionId());
            porSedeMap.computeIfAbsent(sedeKey, AcumuladorCategoria::new)
                    .agregar(llamadas, hit, miss, total, costo);

            String tipoKey = etiquetaTipo(c.getTipoOperacion());
            porTipoMap.computeIfAbsent(tipoKey, AcumuladorCategoria::new)
                    .agregar(llamadas, hit, miss, total, costo);

            if (consultasRecientes.size() < MAX_CONSULTAS_DETALLE) {
                consultasRecientes.add(aConsultaDetalle(c));
            }
        }

        List<DesgloseCategoria> porSede = porSedeMap.values().stream()
                .sorted(Comparator.comparing((AcumuladorCategoria a) -> a.costo).reversed())
                .map(AcumuladorCategoria::aVista)
                .toList();

        List<DesgloseCategoria> porTipo = porTipoMap.values().stream()
                .sorted(Comparator.comparing((AcumuladorCategoria a) -> a.costo).reversed())
                .map(AcumuladorCategoria::aVista)
                .toList();

        long promedioDuracion = lista.isEmpty() ? 0L : (sumDuracion / lista.size());
        String periodoEtiqueta = mesFiltro != null
                ? capitalizar(mesFiltro.format(FORMATO_MES))
                : "Todo el historial";

        return new DetalleInstitucionConsumo(
                institucionId,
                nombreInst,
                subtituloInst,
                periodoEtiqueta,
                mesFiltro == null ? "" : mesFiltro.toString(),
                formatearUsdDetalle(sumCostoTotal),
                formatearUsdDetalle(sumAhorro),
                formatearPorcentaje(sumHit, sumHit + sumMiss),
                lista.size(),
                sumLlamadas,
                usuarios.size(),
                formatearDuracion(promedioDuracion),
                formatearEntero(sumTotal),
                formatearEntero(sumHit),
                formatearEntero(sumMiss),
                formatearEntero(sumOut),
                formatearEntero(sumReason),
                sumReason > 0,
                formatearUsdDetalle(sumCostoHit),
                formatearUsdDetalle(sumCostoMiss),
                formatearUsdDetalle(sumCostoOut),
                porSede,
                porTipo,
                consultasRecientes,
                consultasRecientes.size());
    }

    private AcumuladoInstitucion construirAcumulado(Long instId, String nombre, String subtitulo,
            String cedula, String ubicacion, int totalSedes, List<AsistenteConsumo> lista) {
        long consultas = lista.size();
        long llamadas = 0L;
        long totalTokens = 0L;
        long hitTokens = 0L;
        long missTokens = 0L;
        BigDecimal costo = BigDecimal.ZERO;
        BigDecimal ahorro = BigDecimal.ZERO;
        Set<Long> usuarios = new HashSet<>();
        Set<Long> sedes = new HashSet<>();
        LocalDateTime ultimoUso = null;
        Set<String> nombresSede = new LinkedHashSet<>();

        for (AsistenteConsumo c : lista) {
            llamadas += c.getCantidadLlamadas() == null ? 0 : c.getCantidadLlamadas();
            totalTokens += valorLargo(c.getTotalTokens());
            hitTokens += valorLargo(c.getPromptCacheHitTokens());
            missTokens += valorLargo(c.getPromptCacheMissTokens());
            if (c.getCostoEstimadoUsd() != null) {
                costo = costo.add(c.getCostoEstimadoUsd());
            }
            if (c.getAhorroCacheUsd() != null) {
                ahorro = ahorro.add(c.getAhorroCacheUsd());
            }
            if (c.getUsuarioId() != null) {
                usuarios.add(c.getUsuarioId());
            }
            if (c.getDireccionId() != null) {
                sedes.add(c.getDireccionId());
            }
            if (c.getDireccionNombre() != null && !c.getDireccionNombre().isBlank()) {
                nombresSede.add(c.getDireccionNombre());
            }
            if (c.getCreadoEn() != null && (ultimoUso == null || c.getCreadoEn().isAfter(ultimoUso))) {
                ultimoUso = c.getCreadoEn();
            }
        }
        return new AcumuladoInstitucion(instId, nombre, subtitulo, cedula, ubicacion,
                String.join(" ", nombresSede), sedes.size(), totalSedes, consultas, llamadas,
                usuarios.size(), totalTokens, hitTokens, missTokens, costo, ahorro, ultimoUso);
    }

    private FilaInstitucionConsumo aFilaInstitucion(AcumuladoInstitucion a) {
        return new FilaInstitucionConsumo(
                a.institucionId,
                a.nombre,
                a.subtitulo,
                a.sedesConActividad,
                a.totalSedes,
                a.consultas,
                a.llamadas,
                a.usuariosActivos,
                formatearEntero(a.totalTokens),
                formatearPorcentaje(a.hitTokens, a.hitTokens + a.missTokens),
                formatearUsdDetalle(a.ahorroUsd),
                formatearUsdDetalle(a.costoUsd),
                a.ultimoUso != null ? a.ultimoUso.format(FORMATO_FECHA) : "—",
                a.consultas > 0);
    }

    private ConsultaDetalle aConsultaDetalle(AsistenteConsumo c) {
        long hit = valorLargo(c.getPromptCacheHitTokens());
        long miss = valorLargo(c.getPromptCacheMissTokens());
        long total = valorLargo(c.getTotalTokens());
        List<String> herramientasLista = new ArrayList<>();
        if (c.getHerramientas() != null && !c.getHerramientas().isBlank()) {
            for (String h : c.getHerramientas().split(",")) {
                String limpio = h.trim();
                if (!limpio.isEmpty()) {
                    herramientasLista.add(limpio);
                }
            }
        }
        return new ConsultaDetalle(
                c.getId(),
                c.getCreadoEn() != null ? c.getCreadoEn().format(FORMATO_FECHA) : "—",
                textoO(c.getDireccionNombre(), "—"),
                textoO(c.getUsuarioNombre(), "Usuario del sistema"),
                textoO(c.getUsuarioRol(), "—"),
                etiquetaTipo(c.getTipoOperacion()),
                AsistenteTarifaDeepSeek.etiquetaModelo(c.getModelo()),
                etiquetaFranjaCorta(c.getFranjaTarifa()),
                c.getCantidadLlamadas() == null ? 0 : c.getCantidadLlamadas(),
                formatearDuracion(valorLargo(c.getDuracionMs())),
                formatearEntero(total),
                formatearPorcentaje(hit, hit + miss),
                formatearUsdDetalle(c.getCostoEstimadoUsd()),
                c.getEstado(),
                etiquetaEstado(c.getEstado()),
                herramientasLista,
                c.getExtractoConsulta(),
                parsearPasos(c.getDetalleLlamadasJson()));
    }

    private boolean coincideInstitucion(AcumuladoInstitucion a, String qNorm, String campo) {
        String nombre = normalizarTexto(a.nombre);
        String cedula = normalizarTexto(a.cedula);
        String ubicacion = normalizarTexto(a.ubicacion);
        String sedes = normalizarTexto(a.nombresSede);
        return switch (campo) {
            case "institucion" -> nombre.contains(qNorm);
            case "cedula" -> cedula.contains(qNorm);
            case "ubicacion" -> ubicacion.contains(qNorm);
            case "sede" -> sedes.contains(qNorm);
            default -> nombre.contains(qNorm) || cedula.contains(qNorm) || ubicacion.contains(qNorm) || sedes.contains(qNorm);
        };
    }

    private static String subtituloInstitucion(Institucion inst) {
        List<String> partes = new ArrayList<>();
        if (inst.getCedula() != null && !inst.getCedula().isBlank()) {
            partes.add(inst.getCedula().trim());
        }
        String ubic = inst.getUbicacionResumen();
        if (ubic != null && !ubic.isBlank()) {
            partes.add(ubic);
        }
        int sedes = inst.getDirecciones() == null ? 0 : inst.getDirecciones().size();
        if (sedes > 0) {
            partes.add(sedes + (sedes == 1 ? " sede" : " sedes"));
        }
        return partes.isEmpty() ? "—" : String.join(" · ", partes);
    }

    private List<PasoLlamada> parsearPasos(String jsonTexto) {
        List<PasoLlamada> pasos = new ArrayList<>();
        if (jsonTexto == null || jsonTexto.isBlank()) {
            return pasos;
        }
        try {
            JsonNode arr = JSON.readTree(jsonTexto);
            if (!arr.isArray()) {
                return pasos;
            }
            for (JsonNode n : arr) {
                BigDecimal costo = parsearDecimal(n.path("costoUsd").asText("0"));
                pasos.add(new PasoLlamada(
                        n.path("paso").asText("Llamada"),
                        AsistenteTarifaDeepSeek.etiquetaModelo(n.path("modelo").asText("")),
                        etiquetaFranjaCorta(n.path("franja").asText(AsistenteTarifaDeepSeek.FRANJA_OFF_PEAK)),
                        formatearEntero(n.path("cacheHit").asLong(0)),
                        formatearEntero(n.path("cacheMiss").asLong(0)),
                        formatearEntero(n.path("output").asLong(0)),
                        formatearEntero(n.path("reasoning").asLong(0)),
                        formatearDuracion(n.path("duracionMs").asLong(0)),
                        formatearUsdDetalle(costo)));
            }
        } catch (Exception e) {
            log.debug("No se pudo leer detalle_llamadas_json: {}", e.getMessage());
        }
        return pasos;
    }

    private static final class AcumuladoInstitucion {
        final Long institucionId;
        final String nombre;
        final String subtitulo;
        final String cedula;
        final String ubicacion;
        final String nombresSede;
        final int sedesConActividad;
        final int totalSedes;
        final long consultas;
        final long llamadas;
        final long usuariosActivos;
        final long totalTokens;
        final long hitTokens;
        final long missTokens;
        final BigDecimal costoUsd;
        final BigDecimal ahorroUsd;
        final LocalDateTime ultimoUso;

        AcumuladoInstitucion(Long institucionId, String nombre, String subtitulo, String cedula, String ubicacion,
                String nombresSede, int sedesConActividad, int totalSedes, long consultas, long llamadas,
                long usuariosActivos, long totalTokens, long hitTokens, long missTokens,
                BigDecimal costoUsd, BigDecimal ahorroUsd, LocalDateTime ultimoUso) {
            this.institucionId = institucionId;
            this.nombre = nombre;
            this.subtitulo = subtitulo;
            this.cedula = cedula;
            this.ubicacion = ubicacion;
            this.nombresSede = nombresSede;
            this.sedesConActividad = sedesConActividad;
            this.totalSedes = totalSedes;
            this.consultas = consultas;
            this.llamadas = llamadas;
            this.usuariosActivos = usuariosActivos;
            this.totalTokens = totalTokens;
            this.hitTokens = hitTokens;
            this.missTokens = missTokens;
            this.costoUsd = costoUsd;
            this.ahorroUsd = ahorroUsd;
            this.ultimoUso = ultimoUso;
        }
    }

    private static final class AcumuladorCategoria {
        final String nombre;
        long consultas;
        long llamadas;
        long hit;
        long miss;
        long totalTokens;
        BigDecimal costo = BigDecimal.ZERO;

        AcumuladorCategoria(String nombre) {
            this.nombre = nombre;
        }

        void agregar(int llamadasConsulta, long hitConsulta, long missConsulta, long totalConsulta, BigDecimal costoConsulta) {
            this.consultas++;
            this.llamadas += llamadasConsulta;
            this.hit += hitConsulta;
            this.miss += missConsulta;
            this.totalTokens += totalConsulta;
            this.costo = this.costo.add(costoConsulta);
        }

        DesgloseCategoria aVista() {
            return new DesgloseCategoria(
                    nombre,
                    consultas,
                    llamadas,
                    formatearEntero(totalTokens),
                    formatearPorcentaje(hit, hit + miss),
                    formatearUsdDetalle(costo));
        }
    }

    private static String serializarHerramientas(List<String> herramientas) {
        if (herramientas == null || herramientas.isEmpty()) {
            return null;
        }
        Set<String> unicas = new LinkedHashSet<>();
        for (String h : herramientas) {
            if (h != null && !h.isBlank()) {
                unicas.add(h.trim());
            }
        }
        if (unicas.isEmpty()) {
            return null;
        }
        return recortar(String.join(", ", unicas), 500);
    }

    private static String serializarPasos(List<Map<String, Object>> pasos) {
        try {
            return JSON.writeValueAsString(pasos);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static List<Integer> paginasVisibles(int actual, int total) {
        List<Integer> out = new ArrayList<>();
        if (total <= 7) {
            for (int i = 1; i <= total; i++) {
                out.add(i);
            }
            return out;
        }
        out.add(1);
        int desde = Math.max(2, actual - 1);
        int hasta = Math.min(total - 1, actual + 1);
        if (desde > 2) {
            out.add(-1);
        }
        for (int i = desde; i <= hasta; i++) {
            out.add(i);
        }
        if (hasta < total - 1) {
            out.add(-1);
        }
        out.add(total);
        return out;
    }

    private static String normalizarTipo(String tipo) {
        if (tipo == null || tipo.isBlank()) {
            return TIPO_OTRO;
        }
        return switch (tipo.trim().toUpperCase()) {
            case TIPO_CONSULTA -> TIPO_CONSULTA;
            case TIPO_GUIA -> TIPO_GUIA;
            case TIPO_SALUDO -> TIPO_SALUDO;
            case TIPO_RESUMEN_DIA -> TIPO_RESUMEN_DIA;
            case TIPO_FUERA_AMBITO -> TIPO_FUERA_AMBITO;
            case TIPO_ACCION -> TIPO_ACCION;
            default -> TIPO_OTRO;
        };
    }

    private static String etiquetaTipo(String tipo) {
        if (tipo == null) {
            return "Otro";
        }
        return switch (tipo) {
            case TIPO_CONSULTA -> "Consulta de datos";
            case TIPO_GUIA -> "Guía de uso";
            case TIPO_SALUDO -> "Saludo";
            case TIPO_RESUMEN_DIA -> "Resumen diario";
            case TIPO_FUERA_AMBITO -> "Fuera de ámbito";
            case TIPO_ACCION -> "Solicitud de acción";
            default -> "Otro";
        };
    }

    private static String etiquetaEstado(String estado) {
        return ESTADO_ERROR_API.equals(estado) ? "Error API" : "Completada";
    }

    private static String etiquetaFranjaCorta(String franja) {
        if (AsistenteTarifaDeepSeek.FRANJA_PEAK.equals(franja)) {
            return "Peak";
        }
        if (AsistenteTarifaDeepSeek.FRANJA_MIXTA.equals(franja)) {
            return "Mixta";
        }
        return "Off-Peak";
    }

    private static String normalizarCampo(String campo) {
        if (campo == null || campo.isBlank()) {
            return "todas";
        }
        String c = campo.trim().toLowerCase();
        return switch (c) {
            case "institucion", "cedula", "ubicacion", "sede" -> c;
            default -> "todas";
        };
    }

    private static String normalizarActividad(String actividad) {
        if (actividad == null || actividad.isBlank()) {
            return "TODAS";
        }
        String norm = actividad.trim().toUpperCase();
        return switch (norm) {
            case "CON_CONSUMO", "SIN_CONSUMO" -> norm;
            default -> "TODAS";
        };
    }

    private static YearMonth parsearMes(String mes) {
        if (mes == null || mes.isBlank()) {
            return null;
        }
        try {
            return YearMonth.parse(mes.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String normalizarTexto(String texto) {
        if (texto == null || texto.isBlank()) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private static String formatearEntero(long valor) {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.US);
        sym.setGroupingSeparator(' ');
        DecimalFormat df = new DecimalFormat("#,##0", sym);
        return df.format(Math.max(0L, valor));
    }

    private static String formatearPorcentaje(long parte, long total) {
        if (total <= 0) {
            return "0%";
        }
        double pct = (parte * 100.0) / total;
        return String.format(Locale.US, "%.0f%%", Math.min(100.0, Math.max(0.0, pct)));
    }

    private static String formatearUsdResumen(BigDecimal monto) {
        BigDecimal v = monto == null ? BigDecimal.ZERO : monto;
        if (v.compareTo(BigDecimal.ZERO) == 0) {
            return "$0.0000";
        }
        if (v.compareTo(new BigDecimal("0.01")) < 0) {
            return "$" + v.setScale(6, RoundingMode.HALF_UP).toPlainString();
        }
        return "$" + v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String formatearUsdDetalle(BigDecimal monto) {
        BigDecimal v = monto == null ? BigDecimal.ZERO : monto;
        return "$" + v.setScale(6, RoundingMode.HALF_UP).toPlainString();
    }

    private static String formatearDuracion(long ms) {
        if (ms <= 0) {
            return "—";
        }
        if (ms < 1000) {
            return ms + " ms";
        }
        return String.format(Locale.US, "%.2f s", ms / 1000.0);
    }

    private static BigDecimal parsearDecimal(String texto) {
        try {
            return new BigDecimal(texto);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static long valorLargo(Long v) {
        return v == null ? 0L : v;
    }

    private static String textoO(String valor, String fallback) {
        return (valor == null || valor.isBlank()) ? fallback : valor.trim();
    }

    private static String capitalizar(String texto) {
        if (texto == null || texto.isBlank()) {
            return "";
        }
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private static String recortar(String texto, int max) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.trim();
        if (limpio.isEmpty()) {
            return null;
        }
        return limpio.length() > max ? limpio.substring(0, max) : limpio;
    }

    private static String recortarLimpio(String texto, int max) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.replaceAll("\\s+", " ").trim();
        if (limpio.isEmpty()) {
            return null;
        }
        return limpio.length() > max ? limpio.substring(0, max - 1).trim() + "…" : limpio;
    }
}
