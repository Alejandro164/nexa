package com.chavescr.nexa.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.TareaPlanTrabajo.EstadoTarea;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.service.PlanTrabajoService;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
class TareaDetalleFlujoTest {
    @Autowired private AgendaController controller;
    @Autowired private PlanTrabajoService planes;
    @Autowired private DireccionRepository direcciones;
    @Autowired private EntityManager em;

    @Test
    void crearPlanConVariasTareasYActualizarSoloLaAsignada() throws Exception {
        var sedes = direcciones.findByActivaTrueOrderByNombreAsc().stream()
                .filter(d -> !planes.listarPersonalActivo(d.getId()).isEmpty()).toList();
        assumeFalse(sedes.isEmpty(), "Se necesita personal activo");
        Long direccionId = sedes.get(0).getId();
        Long usuarioId = planes.listarPersonalActivo(direccionId).get(0).getId();
        var session = new MockHttpSession();
        session.setAttribute("SESSION_DIRECCION_ID", direccionId);
        session.setAttribute("SESSION_USUARIO_ID", usuarioId);
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String nombre = "Feria " + java.util.UUID.randomUUID();

        mvc.perform(post("/agenda/plan-trabajo").session(session)
                .param("nombre", nombre).param("estado", "ABIERTO")
                .param("fechaInicio", "2026-04-01").param("fechaFin", "2026-04-30")
                .param("miembroIds", usuarioId.toString())
                .param("tareas[0].titulo", "Reservar el aula").param("tareas[0].estado", "PENDIENTE")
                .param("tareas[0].responsableId", usuarioId.toString())
                .param("tareas[1].titulo", "Preparar materiales").param("tareas[1].estado", "PENDIENTE"))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("HX-Retarget"));
        em.flush();
        em.clear();
        var plan = planes.listarPlanesTrabajo(direccionId).stream().filter(p -> nombre.equals(p.getNombre()))
                .findFirst().orElseThrow();
        var tareas = planes.tareasDelPlan(direccionId, plan.getId());
        assertEquals(2, tareas.size());
        var propias = planes.misTareas(direccionId, usuarioId);
        assertTrue(propias.contains(tareas.get(0)));
        assertFalse(propias.contains(tareas.get(1)));

        mvc.perform(put("/agenda/tareas/{id}/estado", tareas.get(0).getId()).session(session)
                .param("estado", "FINALIZADO")).andExpect(status().isOk());
        em.flush();
        em.clear();
        assertEquals(EstadoTarea.FINALIZADO, planes.tareasDelPlan(direccionId, plan.getId()).get(0).getEstado());
    }
}
