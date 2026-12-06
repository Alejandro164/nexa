package com.chavescr.nexa.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Permisos de Nube Nexa configurados por rol dentro de cada dirección.
 * {@code ROLE_ADMIN} siempre conserva acceso total y no depende de esta tabla.
 */
@Entity
@Table(name = "nube_permiso_rol", uniqueConstraints = {
        @UniqueConstraint(name = "uk_nube_permiso_rol_dir_rol", columnNames = { "direccion_id", "rol" })
})
public class NubePermisoRol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id", nullable = false)
    private Direccion direccion;

    @Column(nullable = false, length = 40)
    private String rol;

    @Column(name = "puede_ver", nullable = false)
    private boolean puedeVer;

    @Column(name = "puede_ver_todos", nullable = false)
    private boolean puedeVerTodos;

    @Column(name = "puede_subir", nullable = false)
    private boolean puedeSubir;

    @Column(name = "puede_modificar", nullable = false)
    private boolean puedeModificar;

    @Column(name = "puede_eliminar", nullable = false)
    private boolean puedeEliminar;

    @Column(name = "puede_compartir", nullable = false)
    private boolean puedeCompartir;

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

    public Direccion getDireccion() {
        return direccion;
    }

    public void setDireccion(Direccion direccion) {
        this.direccion = direccion;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public boolean isPuedeVer() {
        return puedeVer;
    }

    public void setPuedeVer(boolean puedeVer) {
        this.puedeVer = puedeVer;
    }

    public boolean isPuedeVerTodos() {
        return puedeVerTodos;
    }

    public void setPuedeVerTodos(boolean puedeVerTodos) {
        this.puedeVerTodos = puedeVerTodos;
    }

    public boolean isPuedeSubir() {
        return puedeSubir;
    }

    public void setPuedeSubir(boolean puedeSubir) {
        this.puedeSubir = puedeSubir;
    }

    public boolean isPuedeModificar() {
        return puedeModificar;
    }

    public void setPuedeModificar(boolean puedeModificar) {
        this.puedeModificar = puedeModificar;
    }

    public boolean isPuedeEliminar() {
        return puedeEliminar;
    }

    public void setPuedeEliminar(boolean puedeEliminar) {
        this.puedeEliminar = puedeEliminar;
    }

    public boolean isPuedeCompartir() {
        return puedeCompartir;
    }

    public void setPuedeCompartir(boolean puedeCompartir) {
        this.puedeCompartir = puedeCompartir;
    }

    public LocalDateTime getActualizadoEn() {
        return actualizadoEn;
    }

    public void setActualizadoEn(LocalDateTime actualizadoEn) {
        this.actualizadoEn = actualizadoEn;
    }
}
