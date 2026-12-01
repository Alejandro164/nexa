package com.chavescr.nexa.entity;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "materias")
public class Materia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id", nullable = false)
    private Direccion direccion;

    @Column(length = 30)
    private String codigo;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Column(length = 100)
    private String area;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tipo_materia_id")
    private TipoMateria tipoMateria;

    @Column(nullable = false, length = 60)
    private String tipo;

    /** Define los porcentajes de cada rubro en la nota. Nullable en el esquema solo para la migración. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "componente_evaluacion_id")
    private ComponenteEvaluacion componenteEvaluacion;

    @Column(nullable = false, length = 7)
    private String color = "#2d5a87";

    @Column(nullable = false)
    private Boolean activo = true;

    @ColumnDefault("false")
    @Column(nullable = false)
    private Boolean especial = false;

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

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getArea() {
        return area;
    }

    public void setArea(String area) {
        this.area = area;
    }

    public TipoMateria getTipoMateria() {
        return tipoMateria;
    }

    public void setTipoMateria(TipoMateria tipoMateria) {
        this.tipoMateria = tipoMateria;
    }

    public ComponenteEvaluacion getComponenteEvaluacion() {
        return componenteEvaluacion;
    }

    public void setComponenteEvaluacion(ComponenteEvaluacion componenteEvaluacion) {
        this.componenteEvaluacion = componenteEvaluacion;
    }

    public String getTipo() {
        return tipoMateria != null ? tipoMateria.getNombre() : tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public Boolean getActivo() {
        return activo;
    }

    public void setActivo(Boolean activo) {
        this.activo = activo;
    }

    public Boolean getEspecial() {
        return Boolean.TRUE.equals(especial);
    }

    public void setEspecial(Boolean especial) {
        this.especial = Boolean.TRUE.equals(especial);
    }
}
