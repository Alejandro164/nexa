package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Usuario;

class AsistenteHerramientasTest {

    private static final Long DIRECCION = 1L;
    private static final Long PADRE = 50L;
    private static final Long DOCENTE = 10L;

    private final DashboardService dashboardService = mock(DashboardService.class);
    private final DocenteGuiaService docenteGuiaService = mock(DocenteGuiaService.class);
    private final ConfiguracionAcademicaService configuracionAcademicaService = mock(ConfiguracionAcademicaService.class);
    private final HorarioConsultaService horarioConsultaService = mock(HorarioConsultaService.class);

    private AsistenteRegistro registro;
    private NivelAcademico ochoDos;
    private NivelAcademico nueveUno;
    private Usuario hijo;
    private Usuario ajeno;

    @BeforeEach
    void preparar() {
        ochoDos = nivel(80L, 8, "2");
        nueveUno = nivel(91L, 9, "1");
        hijo = estudiante(1L, "José Ramírez", ochoDos);
        ajeno = estudiante(2L, "Ana Mora", nueveUno);
        registro = new AsistenteRegistro(List.of(
                new AsistenteInicioHerramientas(dashboardService),
                new AsistenteEstudiantesHerramientas(dashboardService, docenteGuiaService, configuracionAcademicaService),
                new AsistenteLeccionesHerramientas(dashboardService, configuracionAcademicaService),
                new AsistenteAgendaHerramientas(dashboardService, mock(PlanTrabajoService.class), mock(RecordatorioService.class)),
                new AsistenteHorarioHerramientas(horarioConsultaService),
                new AsistenteClassroomHerramientas(mock(ClassroomService.class)),
                new AsistenteNotasHerramientas(mock(NotasConsultaService.class), configuracionAcademicaService),
                new AsistenteConductaHerramientas(mock(NotaConductaService.class), configuracionAcademicaService),
                new AsistenteGestionHerramientas(mock(GestionAcademicaService.class), mock(PromedioService.class),
                        mock(TipoComponenteService.class), mock(HistorialCambioService.class), mock(SubgrupoService.class),
                        mock(AsistenciaService.class), mock(AlcanceDocenteService.class), configuracionAcademicaService),
                new AsistenteRestoHerramientas(mock(EntregaAcademicaService.class), mock(MensajeriaService.class),
                        mock(ComunicadoService.class), mock(OficioService.class), mock(PersonalService.class),
                        mock(RegimenDisciplinarioService.class), mock(SolicitudService.class), mock(VisitaService.class),
                        mock(RetiroEstudianteService.class), mock(NubeNodoService.class)),
                () -> List.of(escritura())));
    }

    @Test
    void cadaHerramientaSeOfreceSoloAQuienAbreLaPantalla() {
        assertTrue(registro.nombres(ctx("ROLE_DIRECTOR")).contains("rendimiento_del_periodo"));
        assertTrue(registro.nombres(ctx("ROLE_SYSTEM_CONFIG")).contains("rendimiento_del_periodo"));
        assertFalse(registro.nombres(ctx("ROLE_DOCENTE")).contains("rendimiento_del_periodo"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("rendimiento_del_periodo"));
        assertFalse(registro.nombres(ctx("ROLE_PADRE")).contains("rendimiento_del_periodo"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("oficios"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("carga_academica"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("desglose_de_notas"));
        assertFalse(registro.nombres(ctx("ROLE_SYSTEM_CONFIG")).contains("horario_de_la_semana"));
        assertFalse(registro.nombres(ctx("ROLE_SYSTEM_CONFIG")).contains("clases_de_classroom"));
        assertTrue(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("horario_de_la_semana"));
        assertTrue(registro.nombres(ctx("ROLE_PADRE")).contains("mensajes"));
        assertTrue(registro.nombres(ctx("ROLE_DOCENTE")).contains("asistencia_de_estudiante"));
        assertTrue(registro.nombres(ctx("ROLE_DIRECTOR")).contains("nube_nexa"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("visitas"));
        assertFalse(registro.nombres(ctx("ROLE_PADRE")).contains("planes_de_trabajo"));
        assertTrue(registro.nombres(ctx("ROLE_DOCENTE")).contains("contacto"));
        assertFalse(registro.nombres(ctx("ROLE_ESTUDIANTE")).contains("contacto"));
        assertFalse(registro.nombres(cualquier()).contains("borrar_todo"));
    }

    @Test
    void unEstudianteNoPuedeForzarUnaHerramientaQueNoLeToca() {
        ErrorHerramienta error = assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("rendimiento_del_periodo", Map.of(), ctx("ROLE_ESTUDIANTE")));
        assertTrue(error.getMessage().contains("no está disponible"));
        verify(dashboardService, never()).rendimiento(any());
        assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("desglose_de_notas", Map.of(), ctx("ROLE_ESTUDIANTE")));
        assertThrows(ErrorHerramienta.class, () -> registro.ejecutar("oficios", Map.of(), ctx("ROLE_ESTUDIANTE")));
    }

    @Test
    void unDocenteNoPuedePedirElRendimientoAunqueElModeloLoIntente() {
        assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("rendimiento_del_periodo", Map.of(), ctx("ROLE_DOCENTE")));
        verify(dashboardService, never()).rendimiento(any());
    }

    @Test
    void laDireccionSiConsultaElRendimiento() {
        when(dashboardService.rendimiento(DIRECCION)).thenReturn(null);
        registro.ejecutar("rendimiento_del_periodo", Map.of(), ctx("ROLE_DIRECTOR"));
        verify(dashboardService).rendimiento(DIRECCION);
    }

    @Test
    void unPadreSoloVeASusHijos() {
        when(dashboardService.estudiantesDelPadre(PADRE)).thenReturn(List.of(hijo));
        when(dashboardService.estudianteActivoEnDireccion(hijo.getId(), DIRECCION)).thenReturn(Optional.of(hijo));
        when(dashboardService.resumenEstudiantes(eq(DIRECCION), anyList())).thenReturn(List.of());

        registro.ejecutar("resumen_de_estudiante", Map.of("estudiante_id", 1), ctx("ROLE_PADRE"));
        ErrorHerramienta error = assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("resumen_de_estudiante", Map.of("estudiante_id", ajeno.getId()),
                        ctx("ROLE_PADRE")));

        assertTrue(error.getMessage().contains("no tiene acceso"));
        verify(dashboardService).resumenEstudiantes(DIRECCION, List.of(hijo));
    }

    @Test
    void elDocenteVeLosEstudiantesDeSuSeccionGuia() {
        when(docenteGuiaService.listarSecciones(DIRECCION, DOCENTE)).thenReturn(List.of(ochoDos));
        when(dashboardService.estudiantesActivosConNivel(DIRECCION, ochoDos.getId())).thenReturn(List.of(hijo));

        String resultado = registro.ejecutar("buscar_estudiantes", Map.of(), ctx("ROLE_DOCENTE"));

        assertTrue(resultado.contains("José Ramírez"));
        assertFalse(resultado.contains("Ana Mora"));
        assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("resumen_de_estudiante", Map.of("estudiante_id", ajeno.getId()),
                        ctx("ROLE_DOCENTE")));
    }

    @Test
    void laBusquedaIgnoraTildesYFiltraPorSeccion() {
        when(dashboardService.estudiantesActivosConNivel(DIRECCION, null)).thenReturn(List.of(hijo, ajeno));
        when(configuracionAcademicaService.listarNivelesActivos(DIRECCION)).thenReturn(List.of(ochoDos, nueveUno));

        String porNombre = registro.ejecutar("buscar_estudiantes", Map.of("nombre", "jose"), ctx("ROLE_DIRECTOR"));
        String porSeccion = registro.ejecutar("buscar_estudiantes", Map.of("seccion", "9 - 1"), ctx("ROLE_DIRECTOR"));

        assertTrue(porNombre.contains("\"total\":1") && porNombre.contains("José Ramírez"));
        assertTrue(porSeccion.contains("\"total\":1") && porSeccion.contains("Ana Mora"));
        assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("buscar_estudiantes", Map.of("seccion", "12-9"), ctx("ROLE_DIRECTOR")));
    }

    @Test
    void elDocenteConsultaSoloSusPropiasLecciones() {
        when(dashboardService.leccionesDelDia(eq(DIRECCION), eq("LUNES"), eq(DOCENTE), isNull())).thenReturn(List.of());

        registro.ejecutar("lecciones_del_dia", Map.of("dia", "lunes", "seccion", "9-1"), ctx("ROLE_DOCENTE"));

        verify(dashboardService).leccionesDelDia(DIRECCION, "LUNES", DOCENTE, null);
    }

    @Test
    void laAgendaRechazaRangosDeMasDeDosMeses() {
        ErrorHerramienta error = assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("agenda", Map.of("desde", "2026-01-01", "hasta", "2026-06-01"),
                        ctx("ROLE_PADRE")));
        assertTrue(error.getMessage().contains("62"));
    }

    @Test
    void unaHerramientaDesconocidaODeEscrituraNoLlamaAUnServicio() {
        assertThrows(ErrorHerramienta.class, () -> registro.ejecutar("borrar_todo", Map.of(), ctx("ROLE_ADMIN")));
        assertThrows(ErrorHerramienta.class, () -> registro.ejecutar("no_existe", Map.of(), ctx("ROLE_ADMIN")));
        assertFalse(escrituraMarcada);
    }

    private boolean escrituraMarcada;

    private HerramientaAsistente escritura() {
        return new HerramientaAsistente() {
            @Override
            public String nombre() {
                return "borrar_todo";
            }

            @Override
            public Efecto efecto() {
                return Efecto.ESCRITURA;
            }

            @Override
            public Map<String, Object> definicion() {
                return Map.of();
            }

            @Override
            public boolean disponiblePara(ContextoAsistente ctx) {
                return true;
            }

            @Override
            public Object ejecutar(Map<String, Object> entrada, ContextoAsistente ctx) {
                escrituraMarcada = true;
                return "no debe llamarse";
            }
        };
    }

    @Test
    void systemConfigNoConsultaElHorario() {
        assertThrows(ErrorHerramienta.class,
                () -> registro.ejecutar("horario_de_la_semana", Map.of(), ctx("ROLE_SYSTEM_CONFIG")));
        verify(horarioConsultaService, never()).consultar(any(), any(), any(), any(), any(), any());
    }

    private ContextoAsistente ctx(String rol) {
        Long usuarioId = "ROLE_PADRE".equals(rol) ? PADRE : DOCENTE;
        return new ContextoAsistente(DIRECCION, "Liceo de prueba", usuarioId, "Usuario", Set.of(rol));
    }

    private ContextoAsistente cualquier() {
        return ctx("ROLE_ADMIN");
    }

    private static NivelAcademico nivel(Long id, int grado, String seccion) {
        NivelAcademico nivel = new NivelAcademico();
        nivel.setId(id);
        nivel.setGrado(grado);
        nivel.setSeccion(seccion);
        nivel.setActivo(true);
        return nivel;
    }

    private static Usuario estudiante(Long id, String nombre, NivelAcademico nivel) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        usuario.setNombre(nombre);
        usuario.setNivelAcademico(nivel);
        return usuario;
    }
}
