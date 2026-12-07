package com.chavescr.nexa.entity;

import java.time.LocalDateTime;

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
 * Permiso del Chat de Inicio para una combinación de rol y herramienta.
 *
 * <p>Es una sola matriz global (no por dirección), igual que {@link AsistenteConfiguracion}: la
 * administra únicamente {@code ROLE_SYSTEM_CONFIG} desde Configuración → Integraciones → Asistente.
 * Si no existe fila para una combinación, el permiso efectivo es el valor por defecto declarado por
 * la propia herramienta ({@code HerramientaAsistente.disponiblePara}); los valores por defecto
 * reproducen el acceso que cada rol tenía antes de que esta tabla existiera.
 */
@Entity
@Table(name = "asistente_permiso_rol", uniqueConstraints = {
        @UniqueConstraint(name = "uk_asistente_permiso_rol", columnNames = { "rol", "herramienta" })
})
public class AsistentePermisoRol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Nombre del rol, por ejemplo {@code ROLE_DOCENTE}. */
    @Column(nullable = false, length = 30)
    private String rol;

    /** Nombre de la herramienta del chat, por ejemplo {@code desglose_de_notas}. */
    @Column(nullable = false, length = 60)
    private String herramienta;

    @Column(nullable = false)
    private boolean permitido;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @PrePersist
    @PreUpdate
    protected void marcarActualizacion() {
        this.actualizadoEn = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public String getHerramienta() {
        return herramienta;
    }

    public void setHerramienta(String herramienta) {
        this.herramienta = herramienta;
    }

    public boolean isPermitido() {
        return permitido;
    }

    public void setPermitido(boolean permitido) {
        this.permitido = permitido;
    }

    public LocalDateTime getActualizadoEn() {
        return actualizadoEn;
    }

    public void setActualizadoEn(LocalDateTime actualizadoEn) {
        this.actualizadoEn = actualizadoEn;
    }
}
