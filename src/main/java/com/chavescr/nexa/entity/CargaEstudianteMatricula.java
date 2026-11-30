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

/**
 * Estudiante creado por una carga. La matrícula se guarda solo como id, sin clave
 * foránea, para que borrarla desde Matrícula no quede bloqueada por el historial.
 */
@Entity
@Table(name = "carga_estudiante_matriculas")
public class CargaEstudianteMatricula {

    public static final String CREADO = "CREADO";
    public static final String DESHECHO = "DESHECHO";
    public static final String CONSERVADO = "CONSERVADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "carga_id", nullable = false)
    private CargaEstudiantes carga;

    @Column(name = "matricula_id")
    private Long matriculaId;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(length = 30)
    private String cedula;

    @Column(name = "anio_matricula")
    private Integer anioMatricula;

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

    public Long getMatriculaId() {
        return matriculaId;
    }

    public void setMatriculaId(Long matriculaId) {
        this.matriculaId = matriculaId;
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

    public Integer getAnioMatricula() {
        return anioMatricula;
    }

    public void setAnioMatricula(Integer anioMatricula) {
        this.anioMatricula = anioMatricula;
    }

    public String getResultado() {
        return resultado;
    }

    public void setResultado(String resultado) {
        this.resultado = resultado;
    }
}
