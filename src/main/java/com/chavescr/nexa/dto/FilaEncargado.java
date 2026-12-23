package com.chavescr.nexa.dto;

import java.util.List;

public record FilaEncargado(Long id, String nombre, String cedula, String email, String telefono,
                            boolean activo, List<EstudianteFamiliar> estudiantes) {
}
