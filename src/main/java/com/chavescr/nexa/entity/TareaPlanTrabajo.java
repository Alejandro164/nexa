package com.chavescr.nexa.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "tareas_plan_trabajo")
public class TareaPlanTrabajo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String titulo;

    @Column(length = 1000)
    private String descripcion;

    // Solo las tareas anteriores a la integración con planes tienen una fecha propia.
    @Column(name = "fecha_limite", updatable = false)
    private LocalDate fechaLimite;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoTarea estado = EstadoTarea.PENDIENTE;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "miembro_id", nullable = true)
    private MiembroPlanTrabajo miembro;

    // La migración rellena los registros anteriores antes de aplicar NOT NULL.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "direccion_id", updatable = false)
    private Direccion direccion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsable_independiente_id")
    private Usuario responsableIndependiente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_trabajo_id")
    private PlanTrabajo planTrabajo;

    @Column(nullable = false, updatable = false)
    private LocalDateTime fechaAsignacion;

    // Relaciones históricas para que al eliminar una tarea se limpien también sus dependencias.
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "tareas_plan_trabajo_colaboradores",
            joinColumns = @JoinColumn(name = "tarea_id"),
            inverseJoinColumns = @JoinColumn(name = "usuario_id"))
    private Set<Usuario> colaboradores = new LinkedHashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "tareas_plan_trabajo_etiquetas",
            joinColumns = @JoinColumn(name = "tarea_id"),
            inverseJoinColumns = @JoinColumn(name = "etiqueta_id"))
    private Set<EtiquetaTarea> etiquetas = new LinkedHashSet<>();

    @OneToMany(mappedBy = "tarea", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ChecklistItemTarea> checklist = new ArrayList<>();

    @OneToMany(mappedBy = "tarea", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AdjuntoTarea> adjuntos = new ArrayList<>();

    @OneToMany(mappedBy = "tarea", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ActividadTarea> actividad = new ArrayList<>();

    public enum EstadoTarea {
        PENDIENTE("Pendiente"), EN_EJECUCION("En ejecución"), EN_REVISION("En revisión"),
        EN_CORRECCION("En corrección"), FINALIZADO("Finalizado");

        private final String etiqueta;

        EstadoTarea(String etiqueta) { this.etiqueta = etiqueta; }
        public String getEtiqueta() { return etiqueta; }
    }

    @PrePersist
    protected void onCreate() {
        this.fechaAsignacion = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public LocalDate getFechaCalendario() {
        return fechaLimite != null || planTrabajo == null ? fechaLimite : planTrabajo.getFechaFin();
    }
    public EstadoTarea getEstado() { return estado; }
    public void setEstado(EstadoTarea estado) { this.estado = estado; }
    public MiembroPlanTrabajo getMiembro() { return miembro; }
    public void setMiembro(MiembroPlanTrabajo miembro) { this.miembro = miembro; }
    public PlanTrabajo getPlanTrabajo() { return planTrabajo; }
    public void setPlanTrabajo(PlanTrabajo planTrabajo) {
        this.planTrabajo = planTrabajo;
        if (direccion == null && planTrabajo != null) direccion = planTrabajo.getDireccion();
    }
    public Direccion getDireccion() { return direccion; }
    public void setDireccion(Direccion direccion) { this.direccion = direccion; }
    public Usuario getResponsable() { return miembro == null ? responsableIndependiente : miembro.getUsuario(); }
    public void setResponsableIndependiente(Usuario usuario) { this.responsableIndependiente = usuario; }
    public LocalDateTime getFechaAsignacion() { return fechaAsignacion; }
    public void setFechaAsignacion(LocalDateTime fechaAsignacion) { this.fechaAsignacion = fechaAsignacion; }
}
