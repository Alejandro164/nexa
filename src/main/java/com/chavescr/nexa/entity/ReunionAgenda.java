package com.chavescr.nexa.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "agenda_reuniones", indexes = {
        @Index(name = "idx_reuniones_solicitante", columnList = "direccion_id, solicitante_id, inicio"),
        @Index(name = "idx_reuniones_invitado", columnList = "direccion_id, invitado_id, inicio")
})
public class ReunionAgenda {

    public enum Estado { PENDIENTE, CONFIRMADA, RECHAZADA, CANCELADA }
    public enum Modalidad { PRESENCIAL, VIRTUAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id")
    private Direccion direccion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "solicitante_id")
    private Usuario solicitante;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invitado_id")
    private Usuario invitado;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "estudiante_id")
    private Usuario estudiante;

    @Column(nullable = false)
    private LocalDateTime inicio;

    @Column(nullable = false)
    private LocalDateTime fin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private Modalidad modalidad;

    @Column(nullable = false, length = 500)
    private String ubicacion;

    @Column(nullable = false, length = 1000)
    private String motivo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private Estado estado = Estado.PENDIENTE;

    @Column(name = "feedback_solicitante", length = 1000)
    private String feedbackSolicitante;

    @Column(name = "feedback_invitado", length = 1000)
    private String feedbackInvitado;

    // Solo cambia al modificar la propuesta, no al guardar feedback.
    @ColumnDefault("0")
    @Column(nullable = false)
    private long revision;

    protected ReunionAgenda() {}

    public ReunionAgenda(Direccion direccion, Usuario solicitante, Usuario invitado, Usuario estudiante,
            LocalDateTime inicio, LocalDateTime fin, Modalidad modalidad, String ubicacion, String motivo) {
        this.direccion = direccion;
        this.solicitante = solicitante;
        this.invitado = invitado;
        this.estudiante = estudiante;
        definirCita(inicio, fin, modalidad, ubicacion, motivo);
    }

    public void modificar(LocalDateTime inicio, LocalDateTime fin, Modalidad modalidad, String ubicacion, String motivo) {
        if (this.inicio.equals(inicio) && this.fin.equals(fin) && this.modalidad == modalidad
                && this.ubicacion.equals(ubicacion) && this.motivo.equals(motivo)) {
            throw new IllegalArgumentException("No hay cambios en la reunión.");
        }
        definirCita(inicio, fin, modalidad, ubicacion, motivo);
        estado = Estado.PENDIENTE;
        revision++;
    }

    private void definirCita(LocalDateTime inicio, LocalDateTime fin, Modalidad modalidad, String ubicacion, String motivo) {
        this.inicio = inicio;
        this.fin = fin;
        this.modalidad = modalidad;
        this.ubicacion = ubicacion;
        this.motivo = motivo;
    }

    public Long getId() { return id; }
    public long getRevision() { return revision; }
    public Usuario getSolicitante() { return solicitante; }
    public Usuario getInvitado() { return invitado; }
    public Usuario getEstudiante() { return estudiante; }
    public LocalDateTime getInicio() { return inicio; }
    public LocalDateTime getFin() { return fin; }
    public Modalidad getModalidad() { return modalidad; }
    public boolean isVirtual() { return modalidad == Modalidad.VIRTUAL; }
    public String getUbicacion() { return ubicacion; }
    public String getMotivo() { return motivo; }
    public Estado getEstado() { return estado; }
    public void setEstado(Estado estado) { this.estado = estado; }
    public String getFeedbackSolicitante() { return feedbackSolicitante; }
    public String getFeedbackInvitado() { return feedbackInvitado; }

    public void guardarFeedback(Long usuarioId, String feedback) {
        if (solicitante.getId().equals(usuarioId)) feedbackSolicitante = feedback;
        else if (invitado.getId().equals(usuarioId)) feedbackInvitado = feedback;
        else throw new IllegalArgumentException("No participas en esta reunión.");
    }
}
