package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.chavescr.nexa.entity.ClaveComponente;
import com.chavescr.nexa.entity.ComponenteEvaluacion;
import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.repository.ComponenteEvaluacionRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.MateriaRepository;

@ExtendWith(MockitoExtension.class)
class ComponenteEvaluacionServiceTest {

    private static final Long DIRECCION = 2L;
    private static final Long MATERIA = 4L;

    @Mock
    private ComponenteEvaluacionRepository repository;

    @Mock
    private DireccionRepository direccionRepository;

    @Mock
    private MateriaRepository materiaRepository;

    private ComponenteEvaluacionService service;

    @BeforeEach
    void setUp() {
        service = new ComponenteEvaluacionService(repository, direccionRepository, materiaRepository);
    }

    @Test
    void listarDevuelveLosComponentesSinSembrarPredeterminados() {
        ComponenteEvaluacion general = componente(ComponenteEvaluacionService.NOMBRE_GENERAL, 40, 15, 20, 20, 5);
        when(repository.findByDireccionIdOrderByOrdenAscNombreAsc(DIRECCION)).thenReturn(List.of(general));

        List<ComponenteEvaluacion> resultado = service.listar(DIRECCION);

        assertEquals(1, resultado.size());
        assertEquals(ComponenteEvaluacionService.NOMBRE_GENERAL, resultado.get(0).getNombre());
        assertArrayEquals(new int[] { 40, 15, 20, 20, 5 }, resultado.get(0).pesos());
        assertEquals(100, resultado.get(0).getTotal());
        verify(repository, never()).saveAndFlush(any());
        verify(repository, never()).save(any());
    }

    @Test
    void losPorcentajesDebenSumar100() {
        ComponenteEvaluacion datos = componente("Talleres", 40, 15, 20, 20, 0);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar(DIRECCION, datos));

        assertEquals("La suma de los porcentajes debe ser exactamente 100% (actual: 95%)", error.getMessage());
    }

    @Test
    void guardaUnComponenteNuevoEnLaDireccion() {
        Direccion direccion = new Direccion();
        when(direccionRepository.findById(DIRECCION)).thenReturn(Optional.of(direccion));
        when(repository.findByDireccionIdOrderByOrdenAscNombreAsc(DIRECCION)).thenReturn(List.of());
        when(repository.save(any(ComponenteEvaluacion.class))).thenAnswer(invocacion -> invocacion.getArgument(0));

        ComponenteEvaluacion guardado = service.guardar(DIRECCION, componente("  III   Ciclo — Básicas ", 45, 10, 0, 40, 5));

        assertEquals("III Ciclo — Básicas", guardado.getNombre());
        assertEquals(direccion, guardado.getDireccion());
        assertArrayEquals(new int[] { 45, 10, 0, 40, 5 }, guardado.pesos());
    }

    @Test
    void cadaComponentePuedeRenombrarSusRubros() {
        when(direccionRepository.findById(DIRECCION)).thenReturn(Optional.of(new Direccion()));
        when(repository.findByDireccionIdOrderByOrdenAscNombreAsc(DIRECCION)).thenReturn(List.of());
        when(repository.save(any(ComponenteEvaluacion.class))).thenAnswer(invocacion -> invocacion.getArgument(0));
        ComponenteEvaluacion datos = componente("Técnicas", 45, 10, 0, 40, 5);
        datos.setNombreComponente5("  Exámenes   escritos ");
        datos.setNombreComponente2("Cotidiano");
        datos.setNombreComponente3("   ");

        ComponenteEvaluacion guardado = service.guardar(DIRECCION, datos);

        assertEquals("Exámenes escritos", guardado.getNombreComponente5());
        assertNull(guardado.getNombreComponente2());
        assertNull(guardado.getNombreComponente3());
        assertEquals("Exámenes escritos", guardado.getNombresRubros().de(ClaveComponente.EXAMEN));
        assertEquals("Tareas", guardado.getNombresRubros().getTareas());
        assertEquals("Asistencia", guardado.getNombresRubros().de("ASISTENCIA"));
    }

    @Test
    void cadaComponentePuedeElegirElEmojiDeSusRubros() {
        when(direccionRepository.findById(DIRECCION)).thenReturn(Optional.of(new Direccion()));
        when(repository.findByDireccionIdOrderByOrdenAscNombreAsc(DIRECCION)).thenReturn(List.of());
        when(repository.save(any(ComponenteEvaluacion.class))).thenAnswer(invocacion -> invocacion.getArgument(0));
        ComponenteEvaluacion datos = componente("Técnicas", 45, 10, 0, 40, 5);
        datos.setEmojiComponente5(" 🧪 ");
        datos.setEmojiComponente3("📚");
        datos.setEmojiComponente2("✏️");

        ComponenteEvaluacion guardado = service.guardar(DIRECCION, datos);

        assertEquals("🧪", guardado.getEmojiComponente5());
        assertNull(guardado.getEmojiComponente3());
        assertEquals("✏️", guardado.getEmojiComponente2());
        assertEquals("🧪 Pruebas", guardado.getNombresRubros().etiqueta(ClaveComponente.EXAMEN, "📋"));
        assertEquals("📚 Tareas", guardado.getNombresRubros().etiqueta(ClaveComponente.TAREA, "📚"));
    }

    @Test
    void elEmojiDeUnRubroNoPuedeLlevarTexto() {
        ComponenteEvaluacion datos = componente("Técnicas", 45, 10, 0, 40, 5);
        datos.setEmojiComponente4("🎯 hola");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar(DIRECCION, datos));

        assertEquals("El emoji del rubro «Proyecto» no es válido", error.getMessage());
        verify(repository, never()).save(any());
    }

    @Test
    void dosRubrosDelComponenteNoPuedenLlamarseIgual() {
        ComponenteEvaluacion datos = componente("Técnicas", 45, 10, 0, 40, 5);
        datos.setNombreComponente4("tareas");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar(DIRECCION, datos));

        assertEquals("Dos rubros del componente no pueden llamarse «tareas»", error.getMessage());
        verify(repository, never()).save(any());
    }

    @Test
    void elNombreDeUnRubroAdmiteHasta60Caracteres() {
        ComponenteEvaluacion datos = componente("Técnicas", 45, 10, 0, 40, 5);
        datos.setNombreComponente5("x".repeat(61));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar(DIRECCION, datos));

        assertEquals("El nombre del rubro «Pruebas» admite hasta 60 caracteres", error.getMessage());
    }

    @Test
    void laMateriaTomaLosNombresDeSuComponente() {
        Materia materia = new Materia();
        ComponenteEvaluacion componente = componente("Técnicas", 45, 10, 0, 40, 5);
        componente.setNombreComponente5("Exámenes");
        materia.setComponenteEvaluacion(componente);
        when(materiaRepository.findByIdAndDireccionId(MATERIA, DIRECCION)).thenReturn(Optional.of(materia));

        assertEquals("Exámenes", service.nombresDeMateria(DIRECCION, MATERIA).getPruebas());
        assertEquals("Cotidiano", service.nombresDeMateria(DIRECCION, MATERIA).getCotidiano());
    }

    @Test
    void noSeRepiteElNombreEnLaDireccion() {
        when(repository.existsByDireccionIdAndNombreIgnoreCase(DIRECCION, "General")).thenReturn(true);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar(DIRECCION, componente("General", 40, 15, 20, 20, 5)));

        assertEquals("Ya existe un componente con ese nombre", error.getMessage());
    }

    @Test
    void noSeEliminaUnComponenteConMaterias() {
        when(repository.findByIdAndDireccionId(9L, DIRECCION)).thenReturn(Optional.of(new ComponenteEvaluacion()));
        when(materiaRepository.existsByComponenteEvaluacionId(9L)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> service.eliminar(DIRECCION, 9L));

        verify(repository, never()).delete(any());
    }

    @Test
    void laMateriaTomaLosPesosDeSuComponente() {
        Materia materia = new Materia();
        materia.setComponenteEvaluacion(componente("Religión", 70, 25, 0, 0, 5));
        when(materiaRepository.findByIdAndDireccionId(MATERIA, DIRECCION)).thenReturn(Optional.of(materia));

        assertArrayEquals(new int[] { 70, 25, 0, 0, 5 }, service.pesosDeMateria(DIRECCION, MATERIA));
    }

    @Test
    void unaMateriaSinComponenteUsaElRepartoPorDefecto() {
        when(materiaRepository.findByIdAndDireccionId(MATERIA, DIRECCION)).thenReturn(Optional.of(new Materia()));

        assertArrayEquals(new int[] { 40, 15, 20, 20, 5 }, service.pesosDeMateria(DIRECCION, MATERIA));
    }

    private static ComponenteEvaluacion componente(String nombre, int cotidiano, int tareas, int proyecto,
            int pruebas, int asistencia) {
        ComponenteEvaluacion componente = new ComponenteEvaluacion();
        componente.setNombre(nombre);
        componente.setComponente2(cotidiano);
        componente.setComponente3(tareas);
        componente.setComponente4(proyecto);
        componente.setComponente5(pruebas);
        componente.setAsistencia(asistencia);
        return componente;
    }
}
