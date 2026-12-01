package com.chavescr.nexa.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "matriculas_estudiantes")
public class MatriculaEstudiante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id", nullable = false)
    private Direccion direccion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoMatricula estado = EstadoMatricula.PREMATRICULA;

    @Column(name = "borrador_prematricula")
    private Boolean borradorPrematricula = false;

    /** Carga de Excel que creó este borrador. Nulo si se registró a mano. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "carga_estudiantes_id")
    private CargaEstudiantes cargaEstudiantes;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(name = "primer_nombre", length = 50)
    private String primerNombre;

    @Column(name = "segundo_nombre", length = 50)
    private String segundoNombre;

    @Column(name = "primer_apellido", length = 50)
    private String primerApellido;

    @Column(name = "segundo_apellido", length = 50)
    private String segundoApellido;

    @Column(length = 30)
    private String cedula;

    @Column(length = 150)
    private String email;

    @Column(length = 60)
    private String usuario;

    @Column(name = "password_hash")
    private String passwordHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nivel_academico_id")
    private NivelAcademico nivelAcademico;

    @Column(name = "anio_matricula", nullable = false)
    private Integer anioMatricula;

    @Column(name = "fecha_nacimiento")
    private LocalDate fechaNacimiento;

    @Column(length = 30)
    private String genero;

    @Column(length = 80)
    private String nacionalidad;

    @Column(length = 30)
    private String telefono;

    @Column(length = 60)
    private String provincia;

    @Column(length = 80)
    private String canton;

    @Column(length = 80)
    private String distrito;

    @Column(name = "direccion_exacta", length = 300)
    private String direccionExacta;

    @Column(name = "grado_ingreso")
    private Integer gradoIngreso;

    @Column(name = "aprobo_prueba_estandarizada", length = 20)
    private String aproboPruebaEstandarizada;

    @Column(name = "es_plan_nacional")
    private Boolean esPlanNacional;

    @Column(name = "centro_procedencia", length = 150)
    private String centroProcedencia;

    @Column(name = "autoriza_uso_imagen")
    private Boolean autorizaUsoImagen;

    @Column(name = "posee_apoyo_curricular")
    private Boolean poseeApoyoCurricular;

    @Column
    private Boolean becado;

    @Column(length = 300)
    private String enfermedad;

    @Column(length = 300)
    private String medicamentos;

    @Column(name = "numero_poliza", length = 60)
    private String numeroPoliza;

    @Column(name = "poliza_rige")
    private LocalDate polizaRige;

    @Column(name = "poliza_vence")
    private LocalDate polizaVence;

    @Column(nullable = false)
    private Boolean activo = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "estudiante_id")
    private Usuario estudiante;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "matricula_padres",
            joinColumns = @JoinColumn(name = "matricula_id"),
            inverseJoinColumns = @JoinColumn(name = "padre_id"))
    private Set<Usuario> padres = new HashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "matricula_materias_especiales",
            joinColumns = @JoinColumn(name = "matricula_id"),
            inverseJoinColumns = @JoinColumn(name = "materia_id"))
    private Set<Materia> materiasEspeciales = new HashSet<>();

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion;

    @PrePersist
    protected void alCrear() {
        LocalDateTime ahora = LocalDateTime.now();
        if (fechaCreacion == null) {
            fechaCreacion = ahora;
        }
        fechaActualizacion = ahora;
    }

    @PreUpdate
    protected void alActualizar() {
        fechaActualizacion = LocalDateTime.now();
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

    public EstadoMatricula getEstado() {
        return estado;
    }

    public void setEstado(EstadoMatricula estado) {
        this.estado = estado;
    }

    public Boolean getBorradorPrematricula() {
        return borradorPrematricula;
    }

    public void setBorradorPrematricula(Boolean borradorPrematricula) {
        this.borradorPrematricula = borradorPrematricula;
    }

    public CargaEstudiantes getCargaEstudiantes() {
        return cargaEstudiantes;
    }

    public void setCargaEstudiantes(CargaEstudiantes cargaEstudiantes) {
        this.cargaEstudiantes = cargaEstudiantes;
    }

    public boolean esBorrador() {
        return estado == EstadoMatricula.BORRADOR;
    }

    public boolean esBorradorPrematricula() {
        return estado == EstadoMatricula.BORRADOR && Boolean.TRUE.equals(borradorPrematricula);
    }

    public boolean esBorradorMatricula() {
        return estado == EstadoMatricula.BORRADOR && !Boolean.TRUE.equals(borradorPrematricula);
    }

    public boolean esPrematriculaCompleta() {
        return estado == EstadoMatricula.PREMATRICULA;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getPrimerNombre() {
        return primerNombre;
    }

    public void setPrimerNombre(String primerNombre) {
        this.primerNombre = primerNombre;
    }

    public String getSegundoNombre() {
        return segundoNombre;
    }

    public void setSegundoNombre(String segundoNombre) {
        this.segundoNombre = segundoNombre;
    }

    public String getPrimerApellido() {
        return primerApellido;
    }

    public void setPrimerApellido(String primerApellido) {
        this.primerApellido = primerApellido;
    }

    public String getSegundoApellido() {
        return segundoApellido;
    }

    public void setSegundoApellido(String segundoApellido) {
        this.segundoApellido = segundoApellido;
    }

    public String getCedula() {
        return cedula;
    }

    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean tienePassword() {
        return passwordHash != null && !passwordHash.isBlank();
    }

    public boolean esRenovacion() {
        return estudiante != null && estado != EstadoMatricula.COMPLETADA;
    }

    public NivelAcademico getNivelAcademico() {
        return nivelAcademico;
    }

    public void setNivelAcademico(NivelAcademico nivelAcademico) {
        this.nivelAcademico = nivelAcademico;
    }

    public Integer getAnioMatricula() {
        return anioMatricula;
    }

    public void setAnioMatricula(Integer anioMatricula) {
        this.anioMatricula = anioMatricula;
    }

    public Boolean getActivo() {
        return activo;
    }

    public void setActivo(Boolean activo) {
        this.activo = activo;
    }

    public Usuario getEstudiante() {
        return estudiante;
    }

    public void setEstudiante(Usuario estudiante) {
        this.estudiante = estudiante;
    }

    public Set<Usuario> getPadres() {
        return padres;
    }

    public void setPadres(Set<Usuario> padres) {
        this.padres = padres;
    }

    public LocalDateTime getFechaCreacion() {
        return fechaCreacion;
    }

    public void setFechaCreacion(LocalDateTime fechaCreacion) {
        this.fechaCreacion = fechaCreacion;
    }

    public LocalDateTime getFechaActualizacion() {
        return fechaActualizacion;
    }

    public void setFechaActualizacion(LocalDateTime fechaActualizacion) {
        this.fechaActualizacion = fechaActualizacion;
    }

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

    public Set<Materia> getMateriasEspeciales() {
        return materiasEspeciales;
    }

    public void setMateriasEspeciales(Set<Materia> materiasEspeciales) {
        this.materiasEspeciales = materiasEspeciales;
    }
}
