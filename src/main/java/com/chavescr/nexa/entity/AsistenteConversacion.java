package com.chavescr.nexa.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.chavescr.nexa.service.DashboardService;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Conversación diaria del Chat de Inicio para un usuario en una dirección concreta.
 *
 * <p>Cada día abre una fila nueva para que el modelo reciba únicamente el resumen breve del día
 * anterior (guardado en {@code resumen_dia_anterior}) más los mensajes del día actual, mientras
 * el historial visual del chat se presenta de forma continua.
 */
@Entity
@Table(name = "asistente_conversacion", uniqueConstraints = {
        @UniqueConstraint(name = "uk_asistente_conversacion_usuario_dir_fecha",
                columnNames = { "usuario_id", "direccion_id", "fecha" })
})
public class AsistenteConversacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "direccion_id", nullable = false)
    private Long direccionId;

    @Column(nullable = false)
    private LocalDate fecha;

    @Column(name = "resumen_dia_anterior", columnDefinition = "TEXT")
    private String resumenDiaAnterior;

    @Column(name = "resumen_resuelto", nullable = false)
    private boolean resumenResuelto;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @PrePersist
    protected void alCrear() {
        LocalDateTime ahora = LocalDateTime.now(DashboardService.ZONA);
        if (this.creadoEn == null) {
            this.creadoEn = ahora;
        }
        this.actualizadoEn = ahora;
    }

    @PreUpdate
    protected void alActualizar() {
        this.actualizadoEn = LocalDateTime.now(DashboardService.ZONA);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public void setUsuarioId(Long usuarioId) {
        this.usuarioId = usuarioId;
    }

    public Long getDireccionId() {
        return direccionId;
    }

    public void setDireccionId(Long direccionId) {
        this.direccionId = direccionId;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
    }

    public String getResumenDiaAnterior() {
        return resumenDiaAnterior;
    }

    public void setResumenDiaAnterior(String resumenDiaAnterior) {
        this.resumenDiaAnterior = resumenDiaAnterior;
    }

    public boolean isResumenResuelto() {
        return resumenResuelto;
    }

    public void setResumenResuelto(boolean resumenResuelto) {
        this.resumenResuelto = resumenResuelto;
    }

    public LocalDateTime getCreadoEn() {
        return creadoEn;
    }

    public void setCreadoEn(LocalDateTime creadoEn) {
        this.creadoEn = creadoEn;
    }

    public LocalDateTime getActualizadoEn() {
        return actualizadoEn;
    }

    public void setActualizadoEn(LocalDateTime actualizadoEn) {
        this.actualizadoEn = actualizadoEn;
    }
}
