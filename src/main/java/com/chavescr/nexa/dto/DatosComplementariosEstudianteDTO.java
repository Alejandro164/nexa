package com.chavescr.nexa.dto;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

/**
 * Datos personales, de ubicación, académicos, de salud y póliza que acompañan
 * tanto a una prematrícula/matrícula como al expediente definitivo del estudiante.
 */
public class DatosComplementariosEstudianteDTO {

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fechaNacimiento;
    private String genero;
    private String nacionalidad;
    private String telefono;
    private String provincia;
    private String canton;
    private String distrito;
    private String direccionExacta;

    private Integer gradoIngreso;
    private String aproboPruebaEstandarizada;
    private Boolean esPlanNacional;
    private String centroProcedencia;

    private Boolean autorizaUsoImagen;
    private Boolean poseeApoyoCurricular;
    private Boolean becado;
    private String enfermedad;
    private String medicamentos;

    private String numeroPoliza;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate polizaRige;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate polizaVence;

    public LocalDate getFechaNacimiento() {
        return fechaNacimiento;
    }

    public void setFechaNacimiento(LocalDate fechaNacimiento) {
        this.fechaNacimiento = fechaNacimiento;
    }

    public String getGenero() {
        return genero;
    }

    public void setGenero(String genero) {
        this.genero = genero;
    }

    public String getNacionalidad() {
        return nacionalidad;
    }

    public void setNacionalidad(String nacionalidad) {
        this.nacionalidad = nacionalidad;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getProvincia() {
        return provincia;
    }

    public void setProvincia(String provincia) {
        this.provincia = provincia;
    }

    public String getCanton() {
        return canton;
    }

    public void setCanton(String canton) {
        this.canton = canton;
    }

    public String getDistrito() {
        return distrito;
    }

    public void setDistrito(String distrito) {
        this.distrito = distrito;
    }

    public String getDireccionExacta() {
        return direccionExacta;
    }

    public void setDireccionExacta(String direccionExacta) {
        this.direccionExacta = direccionExacta;
    }

    public Integer getGradoIngreso() {
        return gradoIngreso;
    }

    public void setGradoIngreso(Integer gradoIngreso) {
        this.gradoIngreso = gradoIngreso;
    }

    public String getAproboPruebaEstandarizada() {
        return aproboPruebaEstandarizada;
    }

    public void setAproboPruebaEstandarizada(String aproboPruebaEstandarizada) {
        this.aproboPruebaEstandarizada = aproboPruebaEstandarizada;
    }

    public Boolean getEsPlanNacional() {
        return esPlanNacional;
    }

    public void setEsPlanNacional(Boolean esPlanNacional) {
        this.esPlanNacional = esPlanNacional;
    }

    public String getCentroProcedencia() {
        return centroProcedencia;
    }

    public void setCentroProcedencia(String centroProcedencia) {
        this.centroProcedencia = centroProcedencia;
    }

    public Boolean getAutorizaUsoImagen() {
        return autorizaUsoImagen;
    }

    public void setAutorizaUsoImagen(Boolean autorizaUsoImagen) {
        this.autorizaUsoImagen = autorizaUsoImagen;
    }

    public Boolean getPoseeApoyoCurricular() {
        return poseeApoyoCurricular;
    }

    public void setPoseeApoyoCurricular(Boolean poseeApoyoCurricular) {
        this.poseeApoyoCurricular = poseeApoyoCurricular;
    }

    public Boolean getBecado() {
        return becado;
    }

    public void setBecado(Boolean becado) {
        this.becado = becado;
    }

    public String getEnfermedad() {
        return enfermedad;
    }

    public void setEnfermedad(String enfermedad) {
        this.enfermedad = enfermedad;
    }

    public String getMedicamentos() {
        return medicamentos;
    }

    public void setMedicamentos(String medicamentos) {
        this.medicamentos = medicamentos;
    }

    public String getNumeroPoliza() {
        return numeroPoliza;
    }

    public void setNumeroPoliza(String numeroPoliza) {
        this.numeroPoliza = numeroPoliza;
    }

    public LocalDate getPolizaRige() {
        return polizaRige;
    }

    public void setPolizaRige(LocalDate polizaRige) {
        this.polizaRige = polizaRige;
    }

    public LocalDate getPolizaVence() {
        return polizaVence;
    }

    public void setPolizaVence(LocalDate polizaVence) {
        this.polizaVence = polizaVence;
    }
}
