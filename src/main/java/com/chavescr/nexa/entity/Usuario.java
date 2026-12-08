package com.chavescr.nexa.entity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

@Entity
@Table(name = "usuarios")
public class Usuario implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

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

    @Column(unique = true, length = 150)
    private String email;

    @Column(nullable = false, unique = true, length = 60)
    private String usuario; // nombre de usuario (ej: alejandro.chaves)

    @Column(unique = true, length = 30)
    private String cedula; // cédula de identidad costarricense

    @Column(length = 30)
    private String telefono;

    // Lista de teléfonos (permite registrar N números por padre/encargado; el primero se sincroniza en telefono)
    @OneToMany(mappedBy = "usuario", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("orden ASC, id ASC")
    private List<TelefonoUsuario> telefonos = new ArrayList<>();

    @Column(nullable = false)
    private String password;

    @Column(nullable = false)
    private Boolean activo = true;

    // Many-to-Many con Rol
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "usuario_roles", joinColumns = @JoinColumn(name = "usuario_id"), inverseJoinColumns = @JoinColumn(name = "rol_id"))
    private Set<Rol> roles = new HashSet<>();

    // Many-to-Many con Direccion
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "usuario_direcciones", joinColumns = @JoinColumn(name = "usuario_id"), inverseJoinColumns = @JoinColumn(name = "direccion_id"))
    private Set<Direccion> direcciones = new HashSet<>();

    // Many-to-Many auto-referencial: un padre puede tener varios estudiantes asignados
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "padres_estudiantes", joinColumns = @JoinColumn(name = "padre_id"), inverseJoinColumns = @JoinColumn(name = "estudiante_id"))
    private Set<Usuario> estudiantes = new HashSet<>();

    // Lado inverso: los padres asignados a este estudiante
    @ManyToMany(mappedBy = "estudiantes")
    private Set<Usuario> padres = new HashSet<>();

    // Sección (grado + sección) del estudiante, si aplica
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nivel_academico_id")
    private NivelAcademico nivelAcademico;

    // Materias especiales asignadas al estudiante (N por estudiante)
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "estudiante_materias_especiales",
            joinColumns = @JoinColumn(name = "estudiante_id"),
            inverseJoinColumns = @JoinColumn(name = "materia_id"))
    private Set<Materia> materiasEspeciales = new HashSet<>();

    @Column(name = "fecha_nacimiento")
    private LocalDate fechaNacimiento;

    @Column(length = 30)
    private String genero;

    @Column(length = 80)
    private String nacionalidad;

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

    // Última dirección con la que trabajó, para auto-seleccionarla en el próximo login
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ultima_direccion_id")
    private Direccion ultimaDireccion;

    public Usuario() {
    }

    // ─── UserDetails ───────────────────────────────────────────────────────────

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return roles.stream()
                .map(r -> new SimpleGrantedAuthority(r.getNombre()))
                .collect(Collectors.toSet());
    }

    /** Spring Security usa este campo como "username" */
    @Override
    public String getUsername() {
        return email != null ? email : usuario;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return activo;
    }

    // ─── Getters & Setters ─────────────────────────────────────────────────────

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public String getCedula() {
        return cedula;
    }

    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    @JsonIgnore
    public List<TelefonoUsuario> getTelefonos() {
        return telefonos;
    }

    public void setTelefonos(List<TelefonoUsuario> telefonos) {
        this.telefonos = telefonos;
    }

    /** Teléfonos para mostrar en vistas: usa la lista N si existe, o cae al campo simple {@code telefono}. */
    @JsonIgnore
    public List<TelefonoUsuario> getTelefonosVisibles() {
        if (telefonos != null && !telefonos.isEmpty()) {
            return telefonos;
        }
        if (telefono != null && !telefono.isBlank()) {
            return List.of(new TelefonoUsuario(this, telefono.trim(), "Celular", 0));
        }
        return List.of();
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public Boolean getActivo() {
        return activo;
    }

    public void setActivo(Boolean activo) {
        this.activo = activo;
    }

    public Set<Rol> getRoles() {
        return roles;
    }

    public void setRoles(Set<Rol> roles) {
        this.roles = roles;
    }

    @JsonIgnore
    public Set<Direccion> getDirecciones() {
        return direcciones;
    }

    public void setDirecciones(Set<Direccion> direcciones) {
        this.direcciones = direcciones;
    }

    @JsonIgnore
    public Set<Usuario> getEstudiantes() {
        return estudiantes;
    }

    public void setEstudiantes(Set<Usuario> estudiantes) {
        this.estudiantes = estudiantes;
    }

    @JsonIgnore
    public Set<Usuario> getPadres() {
        return padres;
    }

    public void setPadres(Set<Usuario> padres) {
        this.padres = padres;
    }

    public NivelAcademico getNivelAcademico() {
        return nivelAcademico;
    }

    public void setNivelAcademico(NivelAcademico nivelAcademico) {
        this.nivelAcademico = nivelAcademico;
    }

    public Direccion getUltimaDireccion() {
        return ultimaDireccion;
    }

    public void setUltimaDireccion(Direccion ultimaDireccion) {
        this.ultimaDireccion = ultimaDireccion;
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

    @Override
    public String toString() {
        return "Usuario [id=" + id + ", nombre=" + nombre + ", email=" + email + ", usuario=" + usuario + ", cedula="
                + cedula + ", activo=" + activo + ", roles=" + roles + ", direcciones=" + direcciones + "]";
    }
}
