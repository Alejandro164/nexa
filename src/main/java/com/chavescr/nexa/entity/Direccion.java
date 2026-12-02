package com.chavescr.nexa.entity;

import java.util.Collection;
import java.util.Comparator;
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
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "direcciones")
public class Direccion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, length = 20)
    private String cedula;

    @Column(nullable = false, length = 300)
    private String nombre;

    @Column(name = "razon_social", length = 300)
    private String razonSocial;

    @Column(unique = true, length = 50)
    private String codigo;

    @Enumerated(EnumType.STRING)
    @Column(name = "direccion_regional", length = 40)
    private DireccionRegional direccionRegional;

    @Column(length = 2)
    private String circuito;

    @Column(length = 60)
    private String provincia;

    @Column(length = 80)
    private String canton;

    @Column(length = 80)
    private String distrito;

    @Column(length = 200)
    private String direccion;

    @Column(length = 20)
    private String telefono;

    @Column(length = 150)
    private String email;

    @Column(nullable = false)
    private Boolean activa = true;

    /** La que se abre al elegir la institución. Solo una por institución. */
    private Boolean principal = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "institucion_id")
    private Institucion institucion;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private OfertaEducativa oferta;

    @ManyToMany(mappedBy = "direcciones")
    private Set<Usuario> usuarios = new java.util.HashSet<>();

    public Direccion() {
    }

    public Direccion(String nombre, String codigo) {
        this.nombre = nombre;
        this.codigo = codigo;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCedula() {
        return cedula;
    }

    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getRazonSocial() {
        return razonSocial;
    }

    public void setRazonSocial(String razonSocial) {
        this.razonSocial = razonSocial;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public DireccionRegional getDireccionRegional() {
        return direccionRegional;
    }

    public void setDireccionRegional(DireccionRegional direccionRegional) {
        this.direccionRegional = direccionRegional;
    }

    public String getCircuito() {
        return circuito;
    }

    public void setCircuito(String circuito) {
        this.circuito = circuito;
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

    public String getDireccion() {
        return direccion;
    }

    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Boolean getActiva() {
        return activa;
    }

    public void setActiva(Boolean activa) {
        this.activa = activa;
    }

    public boolean isPrincipal() {
        return Boolean.TRUE.equals(principal);
    }

    public void setPrincipal(boolean principal) {
        this.principal = principal;
    }

    public Institucion getInstitucion() {
        return institucion;
    }

    public void setInstitucion(Institucion institucion) {
        this.institucion = institucion;
    }

    public OfertaEducativa getOferta() {
        return oferta;
    }

    public void setOferta(OfertaEducativa oferta) {
        this.oferta = oferta;
    }

    public String getPresentacion() {
        String base = institucion != null && institucion.getNombre() != null ? institucion.getNombre() : nombre;
        if (oferta == null) {
            return base;
        }
        return base + " · " + oferta.getEtiqueta();
    }

    /** Preescolar, luego Primaria, luego Secundaria. El id desempata. */
    public static final Comparator<Direccion> POR_OFERTA = Comparator
            .comparingInt((Direccion d) -> d.getOferta() == null ? Integer.MAX_VALUE : d.getOferta().ordinal())
            .thenComparing(d -> d.getId() == null ? Long.MAX_VALUE : d.getId());

    /**
     * Dirección que se abre al elegir la institución. Si ninguna está marcada, la primera
     * por oferta: así el selector funciona antes de que alguien la configure.
     */
    public static Direccion entrada(Collection<Direccion> grupo) {
        if (grupo == null || grupo.isEmpty()) {
            throw new IllegalArgumentException("La institución no tiene direcciones.");
        }
        return grupo.stream().filter(Direccion::isPrincipal).min(POR_OFERTA)
                .orElseGet(() -> grupo.stream().min(POR_OFERTA).orElseThrow());
    }
}
