package com.chavescr.nexa.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Tarifas oficiales de la API de DeepSeek (USD por 1 millón de tokens) y cálculo del costo estimado
 * diferenciando entrada Cache Hit, entrada Cache Miss, salida y ventana horaria Peak / Off-Peak (UTC).
 *
 * <p>Referencia oficial: {@code api-docs.deepseek.com}:
 * <ul>
 *   <li>Peak: Lunes a Viernes, 01:00–04:00 UTC y 06:00–10:00 UTC.</li>
 *   <li>Off-Peak: resto de horarios y fines de semana (50% de descuento respecto a Peak).</li>
 *   <li>{@code deepseek-flash} (DeepSeek-V4.1-Flash): Off-Peak $0.003 / $0.15 / $0.60; Peak $0.006 / $0.30 / $1.20.</li>
 *   <li>{@code deepseek-v4-pro} (DeepSeek-V4-Pro): Off-Peak $0.022 / $0.66 / $1.98; Peak $0.044 / $1.32 / $3.96.</li>
 * </ul>
 */
public final class AsistenteTarifaDeepSeek {

    public static final String FRANJA_PEAK = "PEAK";
    public static final String FRANJA_OFF_PEAK = "OFF_PEAK";
    public static final String FRANJA_MIXTA = "MIXTA";

    private static final BigDecimal UN_MILLON = new BigDecimal("1000000");
    private static final int ESCALA_USD = 8;

    // deepseek-flash (DeepSeek-V4.1-Flash) — USD por 1M tokens
    private static final Tarifa FLASH_OFF_PEAK = new Tarifa(
            new BigDecimal("0.003"), new BigDecimal("0.15"), new BigDecimal("0.60"), FRANJA_OFF_PEAK);
    private static final Tarifa FLASH_PEAK = new Tarifa(
            new BigDecimal("0.006"), new BigDecimal("0.30"), new BigDecimal("1.20"), FRANJA_PEAK);

    // deepseek-v4-pro (DeepSeek-V4-Pro) — USD por 1M tokens
    private static final Tarifa PRO_OFF_PEAK = new Tarifa(
            new BigDecimal("0.022"), new BigDecimal("0.66"), new BigDecimal("1.98"), FRANJA_OFF_PEAK);
    private static final Tarifa PRO_PEAK = new Tarifa(
            new BigDecimal("0.044"), new BigDecimal("1.32"), new BigDecimal("3.96"), FRANJA_PEAK);

    // Modelos legacy (deepseek-chat / deepseek-reasoner) como respaldo si algún entorno los configura
    private static final Tarifa CHAT_LEGACY_OFF_PEAK = new Tarifa(
            new BigDecimal("0.028"), new BigDecimal("0.28"), new BigDecimal("0.42"), FRANJA_OFF_PEAK);
    private static final Tarifa CHAT_LEGACY_PEAK = new Tarifa(
            new BigDecimal("0.056"), new BigDecimal("0.56"), new BigDecimal("0.84"), FRANJA_PEAK);

    private AsistenteTarifaDeepSeek() {
    }

    public record Tarifa(
            BigDecimal entradaHitPorMillon,
            BigDecimal entradaMissPorMillon,
            BigDecimal salidaPorMillon,
            String franja) {
    }

    public record CalculoCosto(
            String franja,
            Tarifa tarifa,
            BigDecimal costoEntradaHitUsd,
            BigDecimal costoEntradaMissUsd,
            BigDecimal costoSalidaUsd,
            BigDecimal costoTotalUsd,
            BigDecimal ahorroCacheUsd) {
    }

    /**
     * Determina si un instante cae en horario Peak de DeepSeek:
     * lunes a viernes de 01:00 a 04:00 UTC o de 06:00 a 10:00 UTC.
     */
    public static boolean esHorarioPeak(Instant instante) {
        ZonedDateTime utc = (instante == null ? Instant.now() : instante).atZone(ZoneOffset.UTC);
        DayOfWeek dia = utc.getDayOfWeek();
        if (dia == DayOfWeek.SATURDAY || dia == DayOfWeek.SUNDAY) {
            return false;
        }
        int hora = utc.getHour();
        return (hora >= 1 && hora < 4) || (hora >= 6 && hora < 10);
    }

    /** Resuelve la tarifa por 1M de tokens aplicable al modelo y al instante UTC dado. */
    public static Tarifa resolverTarifa(String modelo, Instant instante) {
        boolean peak = esHorarioPeak(instante);
        String norm = modelo == null ? "" : modelo.trim().toLowerCase();
        if (norm.contains("pro")) {
            return peak ? PRO_PEAK : PRO_OFF_PEAK;
        }
        if (norm.contains("flash")) {
            return peak ? FLASH_PEAK : FLASH_OFF_PEAK;
        }
        if (norm.contains("chat") || norm.contains("reasoner")) {
            return peak ? CHAT_LEGACY_PEAK : CHAT_LEGACY_OFF_PEAK;
        }
        return peak ? FLASH_PEAK : FLASH_OFF_PEAK;
    }

    /** Calcula el costo estimado en USD y el ahorro obtenido gracias al caché de prefijo. */
    public static CalculoCosto calcular(String modelo, Instant instante, long cacheHit, long cacheMiss, long output) {
        Tarifa tarifa = resolverTarifa(modelo, instante);
        long hitSeguro = Math.max(0L, cacheHit);
        long missSeguro = Math.max(0L, cacheMiss);
        long outSeguro = Math.max(0L, output);

        BigDecimal costoHit = multiplicarPorMillon(hitSeguro, tarifa.entradaHitPorMillon());
        BigDecimal costoMiss = multiplicarPorMillon(missSeguro, tarifa.entradaMissPorMillon());
        BigDecimal costoSalida = multiplicarPorMillon(outSeguro, tarifa.salidaPorMillon());
        BigDecimal total = costoHit.add(costoMiss).add(costoSalida).setScale(ESCALA_USD, RoundingMode.HALF_UP);

        BigDecimal diferenciaCache = tarifa.entradaMissPorMillon().subtract(tarifa.entradaHitPorMillon());
        BigDecimal ahorro = diferenciaCache.signum() > 0
                ? multiplicarPorMillon(hitSeguro, diferenciaCache)
                : BigDecimal.ZERO.setScale(ESCALA_USD, RoundingMode.HALF_UP);

        return new CalculoCosto(tarifa.franja(), tarifa, costoHit, costoMiss, costoSalida, total, ahorro);
    }

    public static String etiquetaModelo(String modelo) {
        if (modelo == null || modelo.isBlank()) {
            return "DeepSeek";
        }
        String norm = modelo.trim().toLowerCase();
        if (norm.equals("deepseek-flash") || norm.contains("v4.1-flash")) {
            return "DeepSeek 4.1 Flash";
        }
        if (norm.equals("deepseek-v4-pro") || norm.contains("v4-pro")) {
            return "DeepSeek V4 Pro";
        }
        if (norm.equals("deepseek-chat")) {
            return "DeepSeek Chat";
        }
        if (norm.equals("deepseek-reasoner")) {
            return "DeepSeek Reasoner";
        }
        return modelo.trim();
    }

    public static String etiquetaFranja(String franja) {
        if (FRANJA_PEAK.equals(franja)) {
            return "Peak (tarifa estándar)";
        }
        if (FRANJA_MIXTA.equals(franja)) {
            return "Mixta (Peak / Off-Peak)";
        }
        return "Off-Peak (50% desc.)";
    }

    private static BigDecimal multiplicarPorMillon(long tokens, BigDecimal precioPorMillon) {
        if (tokens <= 0 || precioPorMillon == null || precioPorMillon.signum() == 0) {
            return BigDecimal.ZERO.setScale(ESCALA_USD, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(tokens)
                .multiply(precioPorMillon)
                .divide(UN_MILLON, ESCALA_USD, RoundingMode.HALF_UP);
    }
}
