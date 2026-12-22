package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.chavescr.nexa.dto.FormularioPlanTrabajo;
import com.chavescr.nexa.dto.FormularioPlanTrabajo.Tarea;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo.EstadoTarea;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.PlanTrabajoRepository;
import com.chavescr.nexa.repository.TareaPlanTrabajoRepository;

@ExtendWith(MockitoExtension.class)
class PlanTrabajoServiceTest {
    @Mock private PlanTrabajoRepository planes;
    @Mock private TareaPlanTrabajoRepository tareas;
    @InjectMocks private PlanTrabajoService service;
    private final PlanTrabajo plan = new PlanTrabajo();
    private final TareaPlanTrabajo tarea = new TareaPlanTrabajo();

    @BeforeEach
    void preparar() {
        Direccion direccion = new Direccion();
        direccion.setId(1L);
        plan.setId(2L);
        plan.setDireccion(direccion);
        tarea.setId(3L);
        tarea.setPlanTrabajo(plan);
        tarea.setEstado(EstadoTarea.EN_EJECUCION);
    }

    private FormularioPlanTrabajo formulario(List<Tarea> filas, List<Long> eliminar) {
        when(planes.findByIdAndDireccionId(2L, 1L)).thenReturn(Optional.of(plan));
        when(tareas.findByDireccionIdAndPlanTrabajoIdOrderById(1L, 2L)).thenReturn(List.of(tarea));
        return new FormularioPlanTrabajo(2L, "Feria", null, LocalDate.now(), LocalDate.now(),
                plan.getEstado(), List.of(), filas, eliminar);
    }

    @Test
    void cambiarElTituloRespetaElAvanceDelResponsable() {
        var fila = new Tarea(3L, "Preparar", null, EstadoTarea.PENDIENTE, null, EstadoTarea.PENDIENTE);
        service.guardarPlanTrabajo(1L, formulario(List.of(fila), List.of()));
        assertEquals("Preparar", tarea.getTitulo());
        assertEquals(EstadoTarea.EN_EJECUCION, tarea.getEstado());
    }

    @Test
    void unaTareaOmitidaSeConservaHastaQueSeQuiteExpresamente() {
        service.guardarPlanTrabajo(1L, formulario(List.of(), null));
        verify(tareas, never()).delete(tarea);
        service.guardarPlanTrabajo(1L, formulario(List.of(), List.of(3L)));
        verify(tareas).delete(tarea);
    }

    @Test
    void rechazaTareasDeOtrosPlanes() {
        var datos = formulario(List.of(), List.of(99L));
        assertThrows(IllegalArgumentException.class, () -> service.guardarPlanTrabajo(1L, datos));
    }

    @Test
    void soloSePuedeAsignarAMiembrosDelPlan() {
        var fila = new Tarea(null, "Preparar", null, EstadoTarea.PENDIENTE, 5L, null);
        var datos = formulario(List.of(fila), null);
        assertThrows(IllegalArgumentException.class, () -> service.guardarPlanTrabajo(1L, datos));
    }

    @Test
    void noSePuedeActualizarElEstadoDeOtraPersona() {
        Usuario responsable = new Usuario();
        responsable.setId(7L);
        tarea.setPlanTrabajo(null);
        tarea.setResponsableIndependiente(responsable);
        when(tareas.findByIdAndDireccionId(3L, 1L)).thenReturn(Optional.of(tarea));
        assertThrows(IllegalArgumentException.class, () -> service.cambiarEstadoTarea(1L, 8L, 3L, EstadoTarea.FINALIZADO));
        assertEquals(EstadoTarea.EN_EJECUCION, tarea.getEstado());
        service.cambiarEstadoTarea(1L, 7L, 3L, EstadoTarea.FINALIZADO);
        assertEquals(EstadoTarea.FINALIZADO, tarea.getEstado());
    }
}
