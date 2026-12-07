package com.chavescr.nexa.entity;

import java.time.LocalDateTime;

import com.chavescr.nexa.dto.MensajeAsistente;
import com.chavescr.nexa.service.DashboardService;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Un mensaje persistido dentro de una conversación diaria del Chat de Inicio. */
@Entity
@Table(name = "asistente_mensaje")
public class AsistenteMensaje {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversacion_id", nullable = false)
    private AsistenteConversacion conversacion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MensajeAsistente.Rol rol;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String texto;

    @Column(name = "es_error", nullable = false)
    private boolean esError;

    @Column(name = "consulta_nexa", nullable = false)
    private boolean consultaNexa;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    @PrePersist
    protected void alCrear() {
        if (this.creadoEn == null) {
            this.creadoEn = LocalDateTime.now(DashboardService.ZONA);
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public AsistenteConversacion getConversacion() {
        return conversacion;
    }

    public void setConversacion(AsistenteConversacion conversacion) {
        this.conversacion = conversacion;
    }

    public MensajeAsistente.Rol getRol() {
        return rol;
    }

    public void setRol(MensajeAsistente.Rol rol) {
        this.rol = rol;
    }

    public String getTexto() {
        return texto;
    }

    public void setTexto(String texto) {
        this.texto = texto;
    }

    public boolean isEsError() {
        return esError;
    }

    public void setEsError(boolean esError) {
        this.esError = esError;
    }

    public boolean isConsultaNexa() {
        return consultaNexa;
    }

    public void setConsultaNexa(boolean consultaNexa) {
        this.consultaNexa = consultaNexa;
    }

    public LocalDateTime getCreadoEn() {
        return creadoEn;
    }

    public void setCreadoEn(LocalDateTime creadoEn) {
        this.creadoEn = creadoEn;
    }
}
