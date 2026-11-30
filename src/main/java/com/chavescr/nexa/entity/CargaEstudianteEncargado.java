package com.chavescr.nexa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Encargado creado por una carga. El usuario se referencia por id, sin clave foránea. */
@Entity
@Table(name = "carga_estudiante_encargados")
public class CargaEstudianteEncargado {

    public static final String CREADO = "CREADO";
    public static final String ELIMINADO = "ELIMINADO";
    public static final String CONSERVADO = "CONSERVADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "carga_id", nullable = false)
    private CargaEstudiantes carga;

    @Column(name = "usuario_id")
    private Long usuarioId;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(length = 30)
    private String cedula;

    @Column(nullable = false, length = 20)
    private String resultado = CREADO;

    public Long getId() {
        return id;
    }

    public CargaEstudiantes getCarga() {
        return carga;
    }

    public void setCarga(CargaEstudiantes carga) {
        this.carga = carga;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public void setUsuarioId(Long usuarioId) {
        this.usuarioId = usuarioId;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getCedula() {
        return cedula;
    }

    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    public String getResultado() {
        return resultado;
    }

    public void setResultado(String resultado) {
        this.resultado = resultado;
    }
}
