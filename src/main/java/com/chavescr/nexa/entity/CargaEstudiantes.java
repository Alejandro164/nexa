package com.chavescr.nexa.entity;

import java.time.LocalDateTime;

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
import jakarta.persistence.Table;

/** Una importación de matrículas en borrador desde Excel, en una sede. */
@Entity
@Table(name = "cargas_estudiantes")
public class CargaEstudiantes {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id", nullable = false)
    private Direccion direccion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "realizado_por_id")
    private Usuario realizadoPor;

    @Column(name = "nombre_archivo", nullable = false, length = 255)
    private String nombreArchivo;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Column(nullable = false)
    private Integer exitosos = 0;

    @Column(nullable = false)
    private Integer fallidos = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoCargaEstudiantes estado = EstadoCargaEstudiantes.APLICADA;

    @Column(name = "ruta_errores", length = 500)
    private String rutaErrores;

    @Column(name = "nombre_archivo_errores", length = 255)
    private String nombreArchivoErrores;

    @Column(name = "resumen_deshacer", length = 1000)
    private String resumenDeshacer;

    @Column(name = "fecha_deshecha")
    private LocalDateTime fechaDeshecha;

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

    public Usuario getRealizadoPor() {
        return realizadoPor;
    }

    public void setRealizadoPor(Usuario realizadoPor) {
        this.realizadoPor = realizadoPor;
    }

    public String getNombreArchivo() {
        return nombreArchivo;
    }

    public void setNombreArchivo(String nombreArchivo) {
        this.nombreArchivo = nombreArchivo;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public void setFecha(LocalDateTime fecha) {
        this.fecha = fecha;
    }

    public Integer getExitosos() {
        return exitosos;
    }

    public void setExitosos(Integer exitosos) {
        this.exitosos = exitosos;
    }

    public Integer getFallidos() {
        return fallidos;
    }

    public void setFallidos(Integer fallidos) {
        this.fallidos = fallidos;
    }

    public EstadoCargaEstudiantes getEstado() {
        return estado;
    }

    public void setEstado(EstadoCargaEstudiantes estado) {
        this.estado = estado;
    }

    public String getRutaErrores() {
        return rutaErrores;
    }

    public void setRutaErrores(String rutaErrores) {
        this.rutaErrores = rutaErrores;
    }

    public String getNombreArchivoErrores() {
        return nombreArchivoErrores;
    }

    public void setNombreArchivoErrores(String nombreArchivoErrores) {
        this.nombreArchivoErrores = nombreArchivoErrores;
    }

    public String getResumenDeshacer() {
        return resumenDeshacer;
    }

    public void setResumenDeshacer(String resumenDeshacer) {
        this.resumenDeshacer = resumenDeshacer;
    }

    public LocalDateTime getFechaDeshecha() {
        return fechaDeshecha;
    }

    public void setFechaDeshecha(LocalDateTime fechaDeshecha) {
        this.fechaDeshecha = fechaDeshecha;
    }
}
