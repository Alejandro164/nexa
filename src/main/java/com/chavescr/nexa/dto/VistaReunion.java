package com.chavescr.nexa.dto;

import java.time.LocalDateTime;

import com.chavescr.nexa.entity.ReunionAgenda;
import com.chavescr.nexa.entity.ReunionAgenda.Estado;
import com.chavescr.nexa.entity.Usuario;

public record VistaReunion(ReunionAgenda reunion, Long usuarioId, LocalDateTime ahora) {

    public boolean isSolicitante() {
        return reunion.getSolicitante().getId().equals(usuarioId);
    }

    public Usuario getOtraPersona() {
        return isSolicitante() ? reunion.getInvitado() : reunion.getSolicitante();
    }

    public boolean isPorResponder() {
        return !isSolicitante() && reunion.getEstado() == Estado.PENDIENTE && reunion.getInicio().isAfter(ahora);
    }

    public boolean isEditable() {
        return isSolicitante() && isCancelable();
    }

    public boolean isCancelable() {
        return reunion.getInicio().isAfter(ahora) && (reunion.getEstado() == Estado.CONFIRMADA
                || (isSolicitante() && reunion.getEstado() == Estado.PENDIENTE));
    }

    public String getBandeja() {
        if (isPorResponder()) return "responder";
        if (isCancelable() || (reunion.getEstado() == Estado.CONFIRMADA && reunion.getFin().isAfter(ahora))) {
            return "proximas";
        }
        return "historial";
    }

    public String getEstado() {
        return switch (reunion.getEstado()) {
            case PENDIENTE -> !reunion.getInicio().isAfter(ahora) ? "Sin respuesta"
                    : isSolicitante() ? "Esperando respuesta" : "Por responder";
            case CONFIRMADA -> !reunion.getFin().isAfter(ahora) ? "Finalizada"
                    : reunion.getInicio().isAfter(ahora) ? "Confirmada" : "En curso";
            case RECHAZADA -> "Rechazada";
            case CANCELADA -> "Cancelada";
        };
    }
}
