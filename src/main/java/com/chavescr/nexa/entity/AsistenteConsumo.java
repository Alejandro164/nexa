package com.chavescr.nexa.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * Registro persistente del consumo de tokens y costo estimado en USD generado por el Chat Asistente
 * (DeepSeek) para una dirección/institución.
 */
@Entity
@Table(name = "asistente_consumo", indexes = {
        @Index(name = "idx_asistente_consumo_direccion_fecha", columnList = "direccion_id, creado_en"),
        @Index(name = "idx_asistente_consumo_institucion_fecha", columnList = "institucion_id, creado_en")
})
public class AsistenteConsumo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institucion_id")
    private Long institucionId;

    @Column(name = "direccion_id", nullable = false)
    private Long direccionId;

    @Column(name = "direccion_nombre", length = 300)
    private String direccionNombre;

    @Column(name = "usuario_id")
    private Long usuarioId;

    @Column(name = "usuario_nombre", length = 150)
    private String usuarioNombre;

    @Column(name = "usuario_rol", length = 100)
    private String usuarioRol;

    @Column(nullable = false, length = 80)
    private String modelo;

    @Column(name = "tipo_operacion", nullable = false, length = 40)
    private String tipoOperacion;

    @Column(nullable = false, length = 30)
    private String estado;

    @Column(name = "franja_tarifa", nullable = false, length = 20)
    private String franjaTarifa;

    @Column(name = "cantidad_llamadas", nullable = false)
    private Integer cantidadLlamadas = 1;

    @Column(name = "prompt_cache_hit_tokens", nullable = false)
    private Long promptCacheHitTokens = 0L;

    @Column(name = "prompt_cache_miss_tokens", nullable = false)
    private Long promptCacheMissTokens = 0L;

    @Column(name = "completion_tokens", nullable = false)
    private Long completionTokens = 0L;

    @Column(name = "reasoning_tokens", nullable = false)
    private Long reasoningTokens = 0L;

    @Column(name = "total_tokens", nullable = false)
    private Long totalTokens = 0L;

    @Column(name = "costo_entrada_hit_usd", nullable = false, precision = 14, scale = 8)
    private BigDecimal costoEntradaHitUsd = BigDecimal.ZERO;

    @Column(name = "costo_entrada_miss_usd", nullable = false, precision = 14, scale = 8)
    private BigDecimal costoEntradaMissUsd = BigDecimal.ZERO;

    @Column(name = "costo_salida_usd", nullable = false, precision = 14, scale = 8)
    private BigDecimal costoSalidaUsd = BigDecimal.ZERO;

    @Column(name = "costo_estimado_usd", nullable = false, precision = 14, scale = 8)
    private BigDecimal costoEstimadoUsd = BigDecimal.ZERO;

    @Column(name = "ahorro_cache_usd", nullable = false, precision = 14, scale = 8)
    private BigDecimal ahorroCacheUsd = BigDecimal.ZERO;

    @Column(name = "duracion_ms", nullable = false)
    private Long duracionMs = 0L;

    @Column(length = 500)
    private String herramientas;

    @Column(name = "extracto_consulta", length = 240)
    private String extractoConsulta;

    @Column(name = "detalle_llamadas_json", columnDefinition = "TEXT")
    private String detalleLlamadasJson;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getInstitucionId() {
        return institucionId;
    }

    public void setInstitucionId(Long institucionId) {
        this.institucionId = institucionId;
    }

    public Long getDireccionId() {
        return direccionId;
    }

    public void setDireccionId(Long direccionId) {
        this.direccionId = direccionId;
    }

    public String getDireccionNombre() {
        return direccionNombre;
    }

    public void setDireccionNombre(String direccionNombre) {
        this.direccionNombre = direccionNombre;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public void setUsuarioId(Long usuarioId) {
        this.usuarioId = usuarioId;
    }

    public String getUsuarioNombre() {
        return usuarioNombre;
    }

    public void setUsuarioNombre(String usuarioNombre) {
        this.usuarioNombre = usuarioNombre;
    }

    public String getUsuarioRol() {
        return usuarioRol;
    }

    public void setUsuarioRol(String usuarioRol) {
        this.usuarioRol = usuarioRol;
    }

    public String getModelo() {
        return modelo;
    }

    public void setModelo(String modelo) {
        this.modelo = modelo;
    }

    public String getTipoOperacion() {
        return tipoOperacion;
    }

    public void setTipoOperacion(String tipoOperacion) {
        this.tipoOperacion = tipoOperacion;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public String getFranjaTarifa() {
        return franjaTarifa;
    }

    public void setFranjaTarifa(String franjaTarifa) {
        this.franjaTarifa = franjaTarifa;
    }

    public Integer getCantidadLlamadas() {
        return cantidadLlamadas;
    }

    public void setCantidadLlamadas(Integer cantidadLlamadas) {
        this.cantidadLlamadas = cantidadLlamadas;
    }

    public Long getPromptCacheHitTokens() {
        return promptCacheHitTokens;
    }

    public void setPromptCacheHitTokens(Long promptCacheHitTokens) {
        this.promptCacheHitTokens = promptCacheHitTokens;
    }

    public Long getPromptCacheMissTokens() {
        return promptCacheMissTokens;
    }

    public void setPromptCacheMissTokens(Long promptCacheMissTokens) {
        this.promptCacheMissTokens = promptCacheMissTokens;
    }

    public Long getCompletionTokens() {
        return completionTokens;
    }

    public void setCompletionTokens(Long completionTokens) {
        this.completionTokens = completionTokens;
    }

    public Long getReasoningTokens() {
        return reasoningTokens;
    }

    public void setReasoningTokens(Long reasoningTokens) {
        this.reasoningTokens = reasoningTokens;
    }

    public Long getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Long totalTokens) {
        this.totalTokens = totalTokens;
    }

    public BigDecimal getCostoEntradaHitUsd() {
        return costoEntradaHitUsd;
    }

    public void setCostoEntradaHitUsd(BigDecimal costoEntradaHitUsd) {
        this.costoEntradaHitUsd = costoEntradaHitUsd;
    }

    public BigDecimal getCostoEntradaMissUsd() {
        return costoEntradaMissUsd;
    }

    public void setCostoEntradaMissUsd(BigDecimal costoEntradaMissUsd) {
        this.costoEntradaMissUsd = costoEntradaMissUsd;
    }

    public BigDecimal getCostoSalidaUsd() {
        return costoSalidaUsd;
    }

    public void setCostoSalidaUsd(BigDecimal costoSalidaUsd) {
        this.costoSalidaUsd = costoSalidaUsd;
    }

    public BigDecimal getCostoEstimadoUsd() {
        return costoEstimadoUsd;
    }

    public void setCostoEstimadoUsd(BigDecimal costoEstimadoUsd) {
        this.costoEstimadoUsd = costoEstimadoUsd;
    }

    public BigDecimal getAhorroCacheUsd() {
        return ahorroCacheUsd;
    }

    public void setAhorroCacheUsd(BigDecimal ahorroCacheUsd) {
        this.ahorroCacheUsd = ahorroCacheUsd;
    }

    public Long getDuracionMs() {
        return duracionMs;
    }

    public void setDuracionMs(Long duracionMs) {
        this.duracionMs = duracionMs;
    }

    public String getHerramientas() {
        return herramientas;
    }

    public void setHerramientas(String herramientas) {
        this.herramientas = herramientas;
    }

    public String getExtractoConsulta() {
        return extractoConsulta;
    }

    public void setExtractoConsulta(String extractoConsulta) {
        this.extractoConsulta = extractoConsulta;
    }

    public String getDetalleLlamadasJson() {
        return detalleLlamadasJson;
    }

    public void setDetalleLlamadasJson(String detalleLlamadasJson) {
        this.detalleLlamadasJson = detalleLlamadasJson;
    }

    public LocalDateTime getCreadoEn() {
        return creadoEn;
    }

    public void setCreadoEn(LocalDateTime creadoEn) {
        this.creadoEn = creadoEn;
    }
}
