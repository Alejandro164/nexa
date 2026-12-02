package com.chavescr.nexa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.thymeleaf.TemplateSpec;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import com.chavescr.nexa.dto.DiaCalendarioDTO;
import com.chavescr.nexa.dto.EventoCalendarioDTO;
import com.chavescr.nexa.dto.EventoMepDTO;
import com.chavescr.nexa.dto.FilaPromedio;
import com.chavescr.nexa.dto.NotasConductaDetalle;
import com.chavescr.nexa.dto.PestanaRubro;
import com.chavescr.nexa.dto.NotasConductaDetalle.Cuenta;
import com.chavescr.nexa.dto.NotasConductaDetalle.Linea;
import com.chavescr.nexa.dto.NotasConductaDetalle.Registro;
import com.chavescr.nexa.dto.NotasDesgloseFila;
import com.chavescr.nexa.dto.PanelInicio;
import com.chavescr.nexa.dto.VistaEscala;
import com.chavescr.nexa.entity.Aula;
import com.chavescr.nexa.entity.ConfiguracionDireccion;
import com.chavescr.nexa.entity.DiaLaboral;
import com.chavescr.nexa.entity.CicloEducativo;
import com.chavescr.nexa.entity.ComponenteEvaluacion;
import com.chavescr.nexa.entity.EscalaNotas;
import com.chavescr.nexa.entity.HorarioLeccion;
import com.chavescr.nexa.entity.ClaveComponente;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.PeriodoAcademico;
import com.chavescr.nexa.entity.PlanTrabajo;
import com.chavescr.nexa.entity.MiembroPlanTrabajo;
import com.chavescr.nexa.entity.TareaPlanTrabajo;
import com.chavescr.nexa.entity.EtiquetaTarea;
import com.chavescr.nexa.entity.ChecklistItemTarea;
import com.chavescr.nexa.entity.AdjuntoTarea;
import com.chavescr.nexa.entity.ActividadTarea;
import com.chavescr.nexa.entity.RebajaConducta;
import com.chavescr.nexa.entity.Recordatorio;
import com.chavescr.nexa.entity.TipoComponente;
import com.chavescr.nexa.entity.Usuario;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProyectoApplicationTests {

	@Autowired
	private SpringTemplateEngine templateEngine;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void expiredHtmxRequestRedirectsTheWholePageToLogin() throws Exception {
		mockMvc.perform(get("/configuracion-academica/periodos/form")
						.header("HX-Request", "true"))
				.andExpect(status().isOk())
				.andExpect(header().string("HX-Redirect", "/login?expired"))
				.andExpect(content().string(""));
	}

	@Test
	void configuracionAcademicaTemplatesRender() {
		PeriodoAcademico periodo = new PeriodoAcademico();
		periodo.setId(1L);
		periodo.setCodigo("2026-I");
		periodo.setDescripcion("Primer período");
		periodo.setFechaInicio(LocalDate.of(2026, 2, 1));
		periodo.setFechaFin(LocalDate.of(2026, 6, 30));
		periodo.setActivo(true);

		NivelAcademico nivel = new NivelAcademico();
		nivel.setId(1L);
		nivel.setGrado(7);
		nivel.setSeccion("A");
		nivel.setActivo(true);

		Materia materia = new Materia();
		materia.setId(1L);
		materia.setCodigo("MAT-01");
		materia.setNombre("Matemáticas");
		materia.setArea("Ciencias exactas");
		materia.setTipo("Básica");
		materia.setColor("#2563eb");
		materia.setActivo(true);

		Usuario docente = new Usuario();
		docente.setId(1L);
		docente.setNombre("Docente de prueba");

		Aula aula = new Aula();
		aula.setId(1L);
		aula.setNombre("Aula 101");
		aula.setTipo("Regular");
		aula.setCapacidad(30);
		aula.setUbicacion("Pabellón A, Piso 1");
		aula.setActivo(true);

		HorarioLeccion leccion = new HorarioLeccion();
		leccion.setId(1L);
		leccion.setPeriodo(periodo);
		leccion.setNivel(nivel);
		leccion.setMateria(materia);
		leccion.setDocente(docente);
		leccion.setAula(aula);
		leccion.setDia("LUNES");
		leccion.setNumeroLeccion(1);
		leccion.setHoraInicio(LocalTime.of(7, 0));
		leccion.setHoraFin(LocalTime.of(7, 40));

		Context context = new Context();
		context.setVariable("periodos", List.of(periodo));
		context.setVariable("niveles", List.of(nivel));
		context.setVariable("materias", List.of(materia));
		context.setVariable("periodo", periodo);
		context.setVariable("nivel", nivel);
		context.setVariable("materia", materia);
		context.setVariable("periodosActivos", List.of(periodo));
		context.setVariable("nivelesActivos", List.of(nivel));
		context.setVariable("periodoSeleccionado", 1L);
		context.setVariable("nivelSeleccionado", 1L);
		ConfiguracionDireccion configJornada = ConfiguracionDireccion.predeterminada(null);
		context.setVariable("dias", configJornada.getDias());
		context.setVariable("lecciones", configJornada.getLecciones());
		context.setVariable("franjas", configJornada.franjas());
		context.setVariable("recreos", configJornada.recreos());
		context.setVariable("almuerzos", configJornada.almuerzos());
		context.setVariable("configJornada", configJornada);
		context.setVariable("escalaNotas", EscalaNotas.predeterminada());
		context.setVariable("rebajaConducta", RebajaConducta.predeterminada());
		context.setVariable("ciclos", CicloEducativo.values());
		context.setVariable("cicloSeleccionado", CicloEducativo.TERCER_CICLO);
		Map<CicloEducativo, Long> seccionesPorCiclo = new java.util.EnumMap<>(CicloEducativo.class);
		seccionesPorCiclo.put(CicloEducativo.TERCER_CICLO, 3L);
		context.setVariable("seccionesPorCiclo", seccionesPorCiclo);
		context.setVariable("franja", configJornada.franjas().get(1));
		context.setVariable("diasCatalogo", DiaLaboral.CATALOGO);
		context.setVariable("horario", Map.of("1-LUNES", List.of(leccion)));
		// Atributos que agregó el bloqueo de horario por tipo de materia (#22)
		context.setVariable("bloqueosSeccion", Map.of());
		context.setVariable("tiposMateria", List.of());
		context.setVariable("totalLecciones", 1);
		context.setVariable("tipoMateriaBloqueada", null);
		context.setVariable("docentesAsociadosVacios", false);
		context.setVariable("leccion", leccion);
		context.setVariable("periodoId", 1L);
		context.setVariable("nivelId", 1L);
		context.setVariable("docentes", List.of(docente));
		context.setVariable("aulas", List.of(aula));
		context.setVariable("aula", aula);

		List<String> templates = List.of(
				"configuracion-academica/periodos/periodos",
				"configuracion-academica/periodos/form",
				"configuracion-academica/niveles/niveles",
				"configuracion-academica/niveles/form",
				"configuracion-academica/materias/materias",
				"configuracion-academica/materias/form",
				"configuracion-academica/aulas/aulas",
				"configuracion-academica/aulas/form",
				"configuracion-academica/horario/horario",
				"configuracion-academica/horario/form",
				"configuracion-academica/components/confirmar-eliminacion",
				"configuracion-institucional/jornada/jornada",
				"configuracion-institucional/escala-notas/escala-notas");

		templates.forEach(template -> assertFalse(templateEngine.process(template, context).isBlank()));

		String aulasRenderizado = templateEngine.process("configuracion-academica/aulas/aulas", context);
		assertTrue(aulasRenderizado.contains("Aula 101"));
		assertTrue(aulasRenderizado.contains("Pabellón A, Piso 1"));
		assertTrue(aulasRenderizado.contains("/configuracion-academica/aulas/1"));

		String horarioRenderizado = templateEngine.process(
				"configuracion-academica/horario/horario", context);
		assertTrue(horarioRenderizado.contains("Matemáticas"));
		assertTrue(horarioRenderizado.contains("Docente de prueba"));
		assertTrue(horarioRenderizado.contains("Aula 101"));
		assertTrue(horarioRenderizado.contains("schedule-slot schedule-slot-multi"));
		assertFalse(horarioRenderizado.contains(
				"periodoId=1&amp;amp;nivelId=1"));

		String jornadaRenderizado = templateEngine.process(
				"configuracion-institucional/jornada/jornada", context);
		assertTrue(jornadaRenderizado.contains("/configuracion-institucional/jornada"));
		assertTrue(jornadaRenderizado.contains("Guardar jornada"));
		assertFalse(jornadaRenderizado.contains("/configuracion-academica/jornada"));

		String escalaRenderizada = templateEngine.process(
				"configuracion-institucional/escala-notas/escala-notas", context);
		assertTrue(escalaRenderizada.contains("/configuracion-institucional/escala-notas"));
		assertFalse(escalaRenderizada.contains("/configuracion-institucional/escala-notas/rebajas"));
		assertTrue(escalaRenderizada.contains("Guardar cambios"));
		assertTrue(escalaRenderizada.contains("name=\"ciclo\" value=\"TERCER_CICLO\""));
		assertTrue(escalaRenderizada.contains("Cuarto Ciclo"));
		assertTrue(escalaRenderizada.contains("3 secciones"));
		assertFalse(escalaRenderizada.contains("Guardar escala"));
		assertFalse(escalaRenderizada.contains("Guardar rebajas"));
		assertTrue(escalaRenderizada.contains("data-rebajas"));
		assertTrue(escalaRenderizada.contains("data-quien-puntos-boleta=\"PROFESOR_GUIA\""));
		assertTrue(escalaRenderizada.contains("data-tardias-por-ausencia=\"2\""));
		assertTrue(escalaRenderizada.contains("name=\"destinoRebajaAsistencia\""));
		assertTrue(escalaRenderizada.contains("name=\"modoAsistencia\""));
		assertTrue(escalaRenderizada.contains("data-modo-asistencia=\"REGLAMENTO_MEP\""));
		assertTrue(escalaRenderizada.contains("Valores propios del colegio"));
		assertTrue(escalaRenderizada.contains("Cada tardía injustificada cuenta como"));
		assertTrue(escalaRenderizada.contains("Excelente"));
		assertTrue(escalaRenderizada.contains("data-nota-aprobacion=\"70\""));
	}

	@Test
	void promedioMuestraLaAsistenciaSoloSiRebajaElComponente() {
		Materia materia = new Materia();
		materia.setId(1L);
		materia.setNombre("Matemáticas");

		NivelAcademico nivel = new NivelAcademico();
		nivel.setId(1L);
		nivel.setGrado(7);
		nivel.setSeccion("A");

		TipoComponente cotidiano = new TipoComponente();
		cotidiano.setNombre("Cotidiano");

		Usuario estudiante = new Usuario();
		estudiante.setId(1L);
		estudiante.setNombre("Ana Mora");

		Context context = new Context();
		context.setVariable("materias", List.of(materia));
		context.setVariable("niveles", List.of(nivel));
		context.setVariable("materiaId", 1L);
		context.setVariable("nivelId", 1L);
		context.setVariable("tiposComponente", List.of(cotidiano));
		context.setVariable("filas", List.of(new FilaPromedio(estudiante, List.of(80.0), 63, 78.2)));
		context.setVariable("escala", new VistaEscala(List.of(
				new VistaEscala.Tramo("Aprobado", 70, "bueno"),
				new VistaEscala.Tramo("Aplazado", 0, "aplazado"))));
		context.setVariable("esDocente", false);
		context.setVariable("notasEnviadas", false);
		context.setVariable("estudiantesEvaluados", 1);
		context.setVariable("promedioGrupo", 78.2);
		context.setVariable("notaMasAlta", 78.2);
		context.setVariable("notaMasBaja", 78.2);

		context.setVariable("conAsistencia", true);
		context.setVariable("columnasPromedio", 4);
		String conAsistencia = templateEngine.process("gestion-academica/promedio/promedio", context);
		assertTrue(conAsistencia.contains("<th>Asistencia</th>"));
		assertTrue(conAsistencia.contains("63.00") || conAsistencia.contains("63,00"));

		context.setVariable("conAsistencia", false);
		context.setVariable("columnasPromedio", 3);
		String sinAsistencia = templateEngine.process("gestion-academica/promedio/promedio", context);
		assertFalse(sinAsistencia.contains("Asistencia"));
		assertFalse(sinAsistencia.contains(">63<"));
		assertTrue(sinAsistencia.contains("Ana Mora"));
		assertTrue(sinAsistencia.contains("Promedio Final"));
	}

	@Test
	void componentesDeEvaluacionMuestranPorcentajesYAvisoDeAsistencia() {
		ComponenteEvaluacion componente = new ComponenteEvaluacion();
		componente.setId(1L);
		componente.setNombre("III Ciclo — Básicas");
		componente.setDescripcion("Art. 41 a)");
		componente.setComponente2(45);
		componente.setComponente3(10);
		componente.setComponente4(0);
		componente.setComponente5(40);
		componente.setAsistencia(5);

		Context context = new Context();
		context.setVariable("componentesEvaluacion", List.of(componente));
		context.setVariable("materiasPorComponente", Map.of(1L, 18L));
		context.setVariable("componente", componente);
		context.setVariable("materiasDelComponente", 18L);
		context.setVariable("rubrosInicialesJson", "[{\"slot\":\"componente2\",\"campo\":\"componente2\",\"porcentaje\":45}]");

		context.setVariable("asistenciaCuenta", true);
		String tabla = templateEngine.process("configuracion-institucional/componentes/componentes", context);
		assertTrue(tabla.contains("III Ciclo — Básicas"));
		assertTrue(tabla.contains("Art. 41 a)"));
		assertTrue(tabla.contains(">45%<"));
		// Proyecto vale 0% en este componente: su columna no aparece.
		assertFalse(tabla.contains("🎯 Proyecto"));
		assertTrue(tabla.contains(">📋 Pruebas<"));
		assertTrue(tabla.contains(">100%<"));
		assertTrue(tabla.contains(">18 materias<"));
		assertTrue(tabla.contains(">📝 Cotidiano<"));
		assertFalse(tabla.contains("rebajan la conducta"));

		String formulario = templateEngine.process("configuracion-institucional/componentes/formulario", context);
		assertTrue(formulario.contains("x-data=\"rubrosComponente($el)\""));
		assertTrue(formulario.contains("componente2"));
		assertTrue(formulario.contains("18 materias"));

		context.setVariable("asistenciaCuenta", false);
		String sinAsistencia = templateEngine.process("configuracion-institucional/componentes/componentes", context);
		assertTrue(sinAsistencia.contains("rebajan la conducta"));
	}

	@Test
	void cadaComponenteMuestraLosNombresQueLeDioASusRubros() {
		ComponenteEvaluacion componente = new ComponenteEvaluacion();
		componente.setId(1L);
		componente.setNombre("Técnicas");
		componente.setComponente2(45);
		componente.setComponente3(10);
		componente.setComponente4(0);
		componente.setComponente5(40);
		componente.setAsistencia(5);
		componente.setNombreComponente5("Exámenes");

		Context context = new Context();
		context.setVariable("componentesEvaluacion", List.of(componente));
		context.setVariable("materiasPorComponente", Map.of());
		context.setVariable("componente", componente);
		context.setVariable("materiasDelComponente", 0L);
		context.setVariable("asistenciaCuenta", true);
		context.setVariable("rubrosInicialesJson",
				"[{\"slot\":\"componente5\",\"campo\":\"componente5\",\"campoNombre\":\"nombreComponente5\",\"campoEmoji\":\"emojiComponente5\",\"nombre\":\"Exámenes\",\"emoji\":\"\",\"porcentaje\":40}]");

		String tabla = templateEngine.process("configuracion-institucional/componentes/componentes", context);
		// Cada componente tiene su tabla: el nombre propio es el encabezado de la columna, no una nota bajo el porcentaje.
		assertTrue(tabla.contains("class=\"es-propio\">📋 Exámenes</th>"));
		assertTrue(tabla.contains("<th>Total</th>"));
		assertFalse(tabla.contains(">📋 Pruebas<"));

		String formulario = templateEngine.process("configuracion-institucional/componentes/formulario", context);
		assertTrue(formulario.contains("nombreComponente5"));
		assertTrue(formulario.contains("Exámenes"));
		assertTrue(formulario.contains("x-data=\"rubrosComponente($el)\""));

		componente.setEmojiComponente5("🧪");
		context.setVariable("rubrosInicialesJson",
				"[{\"slot\":\"componente5\",\"campo\":\"componente5\",\"campoNombre\":\"nombreComponente5\",\"campoEmoji\":\"emojiComponente5\",\"nombre\":\"Exámenes\",\"emoji\":\"🧪\",\"porcentaje\":40}]");
		String conEmoji = templateEngine.process("configuracion-institucional/componentes/componentes", context);
		assertTrue(conEmoji.contains("class=\"es-propio\">🧪 Exámenes</th>"));
		String formularioEmoji = templateEngine.process("configuracion-institucional/componentes/formulario", context);
		assertTrue(formularioEmoji.contains("emojiComponente5"));
		assertTrue(formularioEmoji.contains("🧪"));
		componente.setEmojiComponente5(null);

		TemplateSpec filas = new TemplateSpec("notas/detalle-por-componente", Set.of("filas"),
				(org.thymeleaf.templatemode.TemplateMode) null, null);
		Context notas = new Context();
		notas.setVariable("escala", new VistaEscala(List.of(new VistaEscala.Tramo("Aprobado", 70, "bueno"))));
		notas.setVariable("conAsistencia", false);
		notas.setVariable("filas", new ArrayList<>(List.of(new NotasDesgloseFila(1L, "Taller", "Prof. Ana", 80,
				null, null, 90, null, 85.0, componente.getNombresRubros()))));
		String desglose = templateEngine.process(filas, notas);
		assertTrue(desglose.contains("data-rubro=\"Exámenes\""));
		assertTrue(desglose.contains("Ver Exámenes de Taller"));
	}

	@Test
	void gestionAcademicaPideLaMateriaYMuestraSoloLosRubrosDeSuComponente() {
		Materia matematica = new Materia();
		matematica.setId(4L);
		matematica.setNombre("Matemática");
		Materia ciencias = new Materia();
		ciencias.setId(7L);
		ciencias.setNombre("Ciencias");

		Context context = new Context();
		context.setVariable("materias", List.of(matematica, ciencias));
		context.setVariable("materiaId", 7L);
		context.setVariable("tabInicial", "EXAMEN");
		context.setVariable("pestanas", List.of(
				new PestanaRubro(ClaveComponente.COTIDIANO, "Cotidiano", "📝", 45,
						"/gestion-academica/cotidiano/indicadores", "indicadores-panel"),
				new PestanaRubro(ClaveComponente.EXAMEN, "Exámenes", "📋", 40,
						"/gestion-academica/examenes", "examenes-panel")));

		TemplateSpec contenido = new TemplateSpec("gestion-academica/index", Set.of("htmx-content"),
				(org.thymeleaf.templatemode.TemplateMode) null, null);
		String html = templateEngine.process(contenido, context);

		assertTrue(html.contains("id=\"ga-materia\""));
		assertTrue(html.contains("<option value=\"7\" selected=\"selected\">Ciencias</option>"));
		assertTrue(html.contains(">📋 Exámenes<"));
		assertTrue(html.contains("data-tab=\"EXAMEN\""));
		assertFalse(html.contains("data-tab=\"PROYECTO\""));
		assertTrue(html.contains("hx-get=\"/gestion-academica/examenes?materiaId=7\""));
		assertTrue(html.contains("hx-get=\"/gestion-academica/promedio?materiaId=7\""));
		assertTrue(html.contains("hx-get=\"/gestion-academica/asistencia?materiaId=7\""));
		assertTrue(html.contains("activeTab: 'EXAMEN'") || html.contains("activeTab: &#39;EXAMEN&#39;"));

		context.setVariable("materias", List.of());
		context.setVariable("materiaId", null);
		context.setVariable("pestanas", List.of());
		String vacio = templateEngine.process(contenido, context);
		assertTrue(vacio.contains("No hay materias para calificar"));
		assertFalse(vacio.contains("class=\"config-tabs-container\""));
	}

	@Test
	void desgloseDeNotasMuestraLaAsistenciaSoloSiRebajaElComponente() {
		TemplateSpec filas = new TemplateSpec("notas/detalle-por-componente", Set.of("filas"),
				(org.thymeleaf.templatemode.TemplateMode) null, null);
		Context context = new Context();
		context.setVariable("escala", new VistaEscala(List.of(
				new VistaEscala.Tramo("Aprobado", 70, "bueno"),
				new VistaEscala.Tramo("Aplazado", 0, "aplazado"))));
		context.setVariable("filas", new ArrayList<>(List.of(
				new NotasDesgloseFila(1L, "Ciencias", "Prof. Laura", 80, null, null, null, 63, 78.2))));

		context.setVariable("conAsistencia", true);
		String conAsistencia = templateEngine.process(filas, context);
		assertTrue(conAsistencia.contains("data-clave=\"ASISTENCIA\""));
		assertTrue(conAsistencia.contains("63.00"));
		assertTrue(conAsistencia.contains("80.00"));
		assertTrue(conAsistencia.contains("78.20"));

		context.setVariable("conAsistencia", false);
		String sinAsistencia = templateEngine.process(filas, context);
		assertFalse(sinAsistencia.contains("ASISTENCIA"));
		assertFalse(sinAsistencia.contains("63.00"));
		assertTrue(sinAsistencia.contains("78.20"));

		context.setVariable("filas", new ArrayList<>());
		assertTrue(templateEngine.process(filas, context).contains("colspan=\"6\""));

		TemplateSpec modal = new TemplateSpec("notas/detalle-por-componente", Set.of("desglose"),
				(org.thymeleaf.templatemode.TemplateMode) null, null);
		context.setVariable("conAsistencia", true);
		String modalConAsistencia = templateEngine.process(modal, context);
		assertTrue(modalConAsistencia.contains("<th>Asistencia</th>"));
		assertTrue(modalConAsistencia.contains("colspan=\"7\""));
		assertTrue(modalConAsistencia.contains("proyecto, pruebas y asistencia."));

		context.setVariable("conAsistencia", false);
		String modalSinAsistencia = templateEngine.process(modal, context);
		assertFalse(modalSinAsistencia.contains("<th>Asistencia</th>"));
		assertTrue(modalSinAsistencia.contains("colspan=\"6\""));
		assertTrue(modalSinAsistencia.contains("las ausencias y tardías rebajan la conducta."));
	}

	@Test
	void detalleDeConductaListaCadaAusenciaSoloSiRebajaLaConducta() {
		TemplateSpec registros = new TemplateSpec("notas/detalle-conducta", Set.of("registros"),
				(org.thymeleaf.templatemode.TemplateMode) null, null);
		Context context = new Context();
		context.setVariable("detalle", new NotasConductaDetalle(false, true, "73.0", new ArrayList<>(List.of(
				new Cuenta("2026-I", new ArrayList<>(List.of(
						new Linea("Boletas", 1, 10),
						new Linea("Ausencias injustificadas", 2, 10, "ausencia-injustificada"))),
						new ArrayList<>(List.of(new Registro("02/03/2026", "Ciencias", "Ausencia injustificada", 5,
								"ausencia-injustificada"))),
						85, 100, null)))));

		String conConducta = templateEngine.process(registros, context);
		assertTrue(conConducta.contains("Ausencias injustificadas"));
		assertTrue(conConducta.contains("−10"));
		assertTrue(conConducta.contains("Ciencias"));
		assertTrue(conConducta.contains("−5"));
		assertTrue(conConducta.contains("data-vista=\"historial\" hidden"));
		assertFalse(conConducta.contains("Cada ausencia y tardía"));
		assertTrue(conConducta.contains("73.0"));
		assertTrue(conConducta.contains("100.00"));
		assertFalse(conConducta.contains("rebajan el componente"));

		String shell = templateEngine.process(
				new TemplateSpec("notas/detalle-conducta", Set.of("detalle"),
						(org.thymeleaf.templatemode.TemplateMode) null, null),
				new Context());
		assertTrue(shell.contains("notas-con-periodo-btn"));
		assertTrue(shell.contains("periodosDelAnio"));

		context.setVariable("detalle", new NotasConductaDetalle(false, false, "90.0", new ArrayList<>(List.of(
				new Cuenta("2026-I", new ArrayList<>(List.of(new Linea("Boletas", 1, 10))),
						new ArrayList<>(), 90, 100, null)))));
		String alComponente = templateEngine.process(registros, context);
		assertTrue(alComponente.contains("rebajan el componente"));
		assertFalse(alComponente.contains("Ausencias injustificadas"));
		assertFalse(alComponente.contains("Cada ausencia"));
	}

	@Test
	void recordatorioTemplatesRenderYReflejanEstado() {
		Recordatorio pendiente = new Recordatorio();
		pendiente.setId(1L);
		pendiente.setTitulo("Revisión de exámenes de reposición");
		pendiente.setDescripcion("Revisar notas pendientes");
		pendiente.setFechaLimite(LocalDate.of(2026, 7, 6).atTime(17, 0));
		pendiente.setEstado(Recordatorio.EstadoRecordatorio.PENDIENTE);

		Context context = new Context();
		context.setVariable("recordatorios", List.of(pendiente));
		context.setVariable("recordatorio", new Recordatorio());
		context.setVariable("error", null);

		String contenido = templateEngine.process("agenda/recordatorio/recordatorios", context);
		assertTrue(contenido.contains("Revisión de exámenes de reposición"));
		assertTrue(contenido.contains("tarea-badge-pendiente"));
		assertTrue(contenido.contains("/agenda/recordatorios/1/estado?estado=COMPLETADO"));

		pendiente.setEstado(Recordatorio.EstadoRecordatorio.COMPLETADO);
		context.setVariable("recordatorios", List.of(pendiente));
		String contenidoCompletado = templateEngine.process("agenda/recordatorio/recordatorios", context);
		assertTrue(contenidoCompletado.contains("tarea-badge-completada"));
		assertTrue(contenidoCompletado.contains("/agenda/recordatorios/1/estado?estado=PENDIENTE"));
	}

	@Test
	void expiredHtmxRequestOnRecordatoriosRedirectsToLogin() throws Exception {
		mockMvc.perform(get("/agenda/recordatorios/form")
						.header("HX-Request", "true"))
				.andExpect(status().isOk())
				.andExpect(header().string("HX-Redirect", "/login?expired"))
				.andExpect(content().string(""));
	}

	@Test
	void actividadInstitucionalTablaRenderaEventosDelMep() {
		EventoMepDTO destacado = new EventoMepDTO();
		destacado.setId("3");
		destacado.setTitulo("Inicio de curso lectivo para Colegios Científicos Costarricenses.");
		destacado.setDescripcion("Inicio del ciclo lectivo 2026.");
		destacado.setLink("https://www.mep.go.cr");
		destacado.setFechaInicio(LocalDate.of(2026, 2, 2));
		destacado.setFechaFin(LocalDate.of(2026, 2, 2));
		destacado.setNombreCategoria("Periodos Lectivos");
		destacado.setDestacado("1");

		EventoMepDTO enRango = new EventoMepDTO();
		enRango.setId("1");
		enRango.setTitulo("Matrícula de estudiantes repetidores.");
		enRango.setFechaInicio(LocalDate.of(2026, 1, 5));
		enRango.setFechaFin(LocalDate.of(2026, 1, 29));
		enRango.setNombreCategoria("Periodo de Matrícula");
		enRango.setDestacado("0");

		Context context = new Context();
		context.setVariable("eventos", List.of(destacado, enRango));

		String html = templateEngine.process(
				new TemplateSpec("agenda/actividad/mep/mep", Set.of("tabla"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);

		assertTrue(html.contains("Inicio de curso lectivo para Colegios Científicos Costarricenses."));
		assertTrue(html.contains("Periodos Lectivos"));
		assertTrue(html.contains("Destacado"));
		assertTrue(html.contains("02/02/2026"));
		assertTrue(html.contains("05/01/2026 – 29/01/2026"));
		assertTrue(html.contains("Ver detalles"));

		context.setVariable("eventos", List.of());
		String htmlVacio = templateEngine.process(
				new TemplateSpec("agenda/actividad/mep/mep", Set.of("tabla"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);
		assertTrue(htmlVacio.contains("No se encontraron actividades del MEP"));
	}

	@Test
	void actividadesDeLaInstitucionUsanElTituloPersonalizadoYUnNombreGenericoSiFaltaElTitulo() {
		EventoMepDTO conTitulo = new EventoMepDTO();
		conTitulo.setId("7");
		conTitulo.setTitulo("Aplicación de la II prueba de ampliación para todos los niveles educativos.");
		conTitulo.setFechaInicio(LocalDate.of(2026, 2, 9));
		conTitulo.setFechaFin(LocalDate.of(2026, 2, 13));
		conTitulo.setNombreCategoria("Pruebas de Ampliación");
		EventoMepDTO personalizado = conTitulo.conSeleccion(true, "Pruebas de ampliación");

		EventoMepDTO sinTitulo = new EventoMepDTO();
		sinTitulo.setId("8");
		sinTitulo.setTitulo(" ");
		sinTitulo.setFechaInicio(LocalDate.of(2026, 3, 1));
		sinTitulo.setFechaFin(LocalDate.of(2026, 3, 1));
		sinTitulo.setNombreCategoria("Otros");

		assertEquals("Pruebas de ampliación", personalizado.getTituloCalendario());
		assertEquals(conTitulo.getTitulo(), conTitulo.conSeleccion(true, "  ").getTituloCalendario());
		assertEquals("Actividad MEP", sinTitulo.getTituloCalendario());

		Context context = new Context();
		context.setVariable("eventos", List.of(personalizado, sinTitulo.conSeleccion(true, null)));
		context.setVariable("puedeCrearActividad", true);

		String html = templateEngine.process(
				new TemplateSpec("agenda/actividad/institucion/institucion", Set.of("tabla"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);

		assertTrue(html.contains("Pruebas de ampliación"));
		assertTrue(html.contains("Aplicación de la II prueba de ampliación para todos los niveles educativos."));
		assertTrue(html.contains("Actividad MEP"));
	}

	@Test
	void actividadInstitucionalModalRenderaDetalleCompleto() {
		EventoMepDTO evento = new EventoMepDTO();
		evento.setId("3");
		evento.setTitulo("Inicio de curso lectivo para Colegios Científicos Costarricenses.");
		evento.setDescripcion("Inicio del ciclo lectivo 2026.");
		evento.setLink("https://www.mep.go.cr");
		evento.setFechaInicio(LocalDate.of(2026, 2, 2));
		evento.setFechaFin(LocalDate.of(2026, 2, 2));
		evento.setNombreCategoria("Periodos Lectivos");
		evento.setSubcategorias(List.of("Colegios Científicos Costarricenses", " "));
		evento.setDestacado("1");

		Context context = new Context();
		context.setVariable("evento", evento);

		String html = templateEngine.process(
				new TemplateSpec("agenda/actividad/actividad", Set.of("detalle-modal"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);

		assertTrue(html.contains("Inicio de curso lectivo para Colegios Científicos Costarricenses."));
		assertTrue(html.contains("Inicio del ciclo lectivo 2026."));
		assertTrue(html.contains("Colegios Científicos Costarricenses"));
		assertTrue(html.contains("https://www.mep.go.cr"));
		assertTrue(html.contains("Destacado"));

		context.setVariable("evento", null);
		String htmlNoEncontrado = templateEngine.process(
				new TemplateSpec("agenda/actividad/actividad", Set.of("detalle-modal"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);
		assertTrue(htmlNoEncontrado.contains("Actividad no encontrada"));
		assertTrue(htmlNoEncontrado.contains("No se encontró información"));
	}

	@Test
	void calendarioVistaMesRenderaEventosConTopeYEventosDeVariosDiasPorDia() {
		LocalDate lunes = LocalDate.of(2026, 7, 6);

		LocalDate martes = lunes.plusDays(1);
		LocalDate jueves = lunes.plusDays(3);
		// Evento de varios días (martes a jueves): se muestra como una etiqueta en cada día.
		java.util.function.Function<LocalDate, EventoCalendarioDTO> examenes = dia -> EventoCalendarioDTO
				.deInstitucional("Semana de Exámenes", "desc", dia, null, martes, jueves);
		List<EventoCalendarioDTO> eventosLunes = List.of(
				EventoCalendarioDTO.deTarea("Tarea 1", "desc", lunes),
				EventoCalendarioDTO.deTarea("Tarea 2", "desc", lunes),
				EventoCalendarioDTO.deTarea("Tarea 3", "desc", lunes),
				EventoCalendarioDTO.deTarea("Tarea 4", "desc", lunes));
		DiaCalendarioDTO diaLunes = new DiaCalendarioDTO(lunes, false, true, eventosLunes);

		DiaCalendarioDTO diaMartes = new DiaCalendarioDTO(martes, false, false,
				List.of(EventoCalendarioDTO.deRecordatorio("Enviar reporte", "desc", martes,
						java.time.LocalTime.of(16, 30)), examenes.apply(martes)));

		DiaCalendarioDTO diaMiercoles = new DiaCalendarioDTO(lunes.plusDays(2), false, false,
				List.of(EventoCalendarioDTO.deInstitucional("Feriado", "desc", lunes.plusDays(2), null,
						lunes.plusDays(2), lunes.plusDays(2)), examenes.apply(lunes.plusDays(2))));

		List<DiaCalendarioDTO> dias = new java.util.ArrayList<>(List.of(diaLunes, diaMartes, diaMiercoles));
		dias.add(new DiaCalendarioDTO(jueves, false, false, List.of(examenes.apply(jueves))));
		for (int i = 4; i < 7; i++) {
			dias.add(new DiaCalendarioDTO(lunes.plusDays(i), false, false, List.of()));
		}

		com.chavescr.nexa.dto.SemanaCalendarioDTO semana = new com.chavescr.nexa.dto.SemanaCalendarioDTO(dias);

		Context context = new Context();
		context.setVariable("vista", "mes");
		context.setVariable("semanas", List.of(semana));
		context.setVariable("miniSemanas", List.of(dias));
		context.setVariable("miniLabel", "Julio 2026");
		context.setVariable("miniAnterior", "2026-06-06");
		context.setVariable("miniSiguiente", "2026-08-06");
		context.setVariable("fechaRef", "2026-07-06");
		context.setVariable("tituloLabel", "Julio 2026");
		context.setVariable("hoyIso", "2026-07-06");
		context.setVariable("fechaAnterior", "2026-06-06");
		context.setVariable("fechaSiguiente", "2026-08-06");

		String html = templateEngine.process("agenda/calendario/calendario", context);

		assertTrue(html.contains("Julio 2026"));
		assertTrue(html.contains("Tarea 1"));
		assertTrue(html.contains("Tarea 2"));
		assertTrue(html.contains("Tarea 3"));
		assertFalse(html.contains("Tarea 4"));
		assertTrue(html.contains("+1 más"));
		assertTrue(html.contains("event-tarea"));
		assertTrue(html.contains("event-recordatorio"));
		assertTrue(html.contains("event-general"));
		assertTrue(html.contains("16:30"));
		assertFalse(html.contains("cal-banda"));
		// Aparece una vez por cada día (martes, miércoles y jueves) y el detalle muestra el rango completo.
		assertEquals(3, html.split("data-titulo=\"Semana de Exámenes\"", -1).length - 1);
		assertTrue(html.contains("Del 7 de julio al 9 de julio de 2026"));
		assertFalse(html.contains("Marcar No Disponible"));
		assertFalse(html.contains("Salas Virtuales"));
	}

	@Test
	void planDeTrabajoRenderaLaListaConLosNombresNuevos() {
		PlanTrabajo plan = new PlanTrabajo();
		plan.setId(5L);
		plan.setNombre("Feria de Ciencias e Innovación 2026");
		plan.setObjetivo("Promover la investigación escolar.");
		plan.setFechaInicio(LocalDate.of(2026, 4, 1));
		plan.setFechaFin(LocalDate.of(2026, 9, 20));

		Context lista = new Context();
		lista.setVariable("planesTrabajo", List.of(plan));
		String htmlLista = templateEngine.process(
				new TemplateSpec("agenda/plan-trabajo/contenido", Set.of("tabla-planes-trabajo"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), lista);
		assertTrue(htmlLista.contains("Feria de Ciencias e Innovación 2026"));
		assertTrue(htmlLista.contains("/agenda/plan-trabajo/form/5"));
		assertTrue(htmlLista.contains("Eliminar plan de trabajo"));
		assertFalse(htmlLista.contains("/agenda/proyectos"));

		Context vacia = new Context();
		vacia.setVariable("planesTrabajo", List.of());
		String htmlVacia = templateEngine.process(
				new TemplateSpec("agenda/plan-trabajo/contenido", Set.of("tabla-planes-trabajo"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), vacia);
		assertTrue(htmlVacia.contains("No hay planes de trabajo. Crea el primero."));

	}

	@Test
	void detalleDeTareaRenderaTodasLasFuncionesYLosCincoEstados() {
		Usuario docente = new Usuario();
		docente.setId(2L);
		docente.setNombre("María Soto");
		Usuario colega = new Usuario();
		colega.setId(3L);
		colega.setNombre("Pedro Mora");

		PlanTrabajo plan = new PlanTrabajo();
		plan.setId(5L);
		plan.setNombre("Feria de Ciencias");
		MiembroPlanTrabajo miembro = new MiembroPlanTrabajo();
		miembro.setId(7L);
		miembro.setUsuario(docente);

		TareaPlanTrabajo tarea = new TareaPlanTrabajo();
		tarea.setId(10L);
		tarea.setTitulo("Redactar el planeamiento");
		tarea.setDescripcion("Incluye objetivos y rúbricas.");
		tarea.setPlanTrabajo(plan);
		tarea.setMiembro(miembro);
		tarea.setEstado(TareaPlanTrabajo.EstadoTarea.EN_REVISION);
		tarea.setFechaInicio(LocalDate.of(2026, 10, 1));
		tarea.setFechaLimite(LocalDate.of(2026, 10, 20));
		tarea.setRecordatorio(TareaPlanTrabajo.RecordatorioTarea.UN_DIA_ANTES);
		tarea.getColaboradores().add(colega);

		EtiquetaTarea urgente = new EtiquetaTarea();
		urgente.setId(1L);
		urgente.setNombre("Urgente");
		urgente.setColor("#eb5a46");
		tarea.getEtiquetas().add(urgente);

		ChecklistItemTarea hecho = new ChecklistItemTarea();
		hecho.setId(1L);
		hecho.setTexto("Revisar objetivos");
		hecho.setCompletado(true);
		ChecklistItemTarea pendiente = new ChecklistItemTarea();
		pendiente.setId(2L);
		pendiente.setTexto("Enviar a dirección");
		tarea.getChecklist().addAll(List.of(hecho, pendiente));

		AdjuntoTarea archivo = new AdjuntoTarea();
		archivo.setId(1L);
		archivo.setNombre("planeamiento.pdf");
		archivo.setRuta("123/agenda-tareas/10/x_planeamiento.pdf");
		archivo.setExtension("PDF");
		archivo.setTamanoBytes(340L * 1024);
		archivo.setSubidoPor(docente);
		archivo.setFechaCreacion(java.time.LocalDateTime.of(2026, 10, 5, 9, 30));
		AdjuntoTarea enlace = new AdjuntoTarea();
		enlace.setId(2L);
		enlace.setNombre("https://www.mep.go.cr/circular");
		enlace.setUrl("https://www.mep.go.cr/circular");
		enlace.setSubidoPor(docente);
		enlace.setFechaCreacion(java.time.LocalDateTime.of(2026, 10, 5, 9, 31));
		tarea.getAdjuntos().addAll(List.of(archivo, enlace));

		ActividadTarea comentario = new ActividadTarea();
		comentario.setId(1L);
		comentario.setUsuario(colega);
		comentario.setTipo(ActividadTarea.TipoActividad.COMENTARIO);
		comentario.setTexto("Falta anexar la rúbrica");
		comentario.setFecha(java.time.LocalDateTime.of(2026, 10, 6, 10, 0));
		ActividadTarea cambio = new ActividadTarea();
		cambio.setId(2L);
		cambio.setUsuario(docente);
		cambio.setTipo(ActividadTarea.TipoActividad.ACTIVIDAD);
		cambio.setTexto("cambió el estado de «Pendiente» a «En revisión»");
		cambio.setFecha(java.time.LocalDateTime.of(2026, 10, 6, 9, 0));
		tarea.getActividad().addAll(List.of(comentario, cambio));

		Usuario candidato = new Usuario();
		candidato.setId(4L);
		candidato.setNombre("Laura Vargas");

		Context context = new Context();
		context.setVariable("tarea", tarea);
		context.setVariable("estados", TareaPlanTrabajo.EstadoTarea.values());
		context.setVariable("recordatorios", TareaPlanTrabajo.RecordatorioTarea.values());
		context.setVariable("etiquetasDisponibles", List.of(urgente));
		context.setVariable("candidatos", List.of(candidato));
		context.setVariable("colores", List.of("#61bd4f", "#eb5a46"));
		context.setVariable("usuarioActualId", 3L);
		context.setVariable("puedeSupervisar", false);

		String html = templateEngine.process(
				new TemplateSpec("agenda/tareas/detalle", Set.of("detalle-cuerpo"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);

		// Cinco estados, con el actual resaltado
		assertTrue(html.contains("Pendiente"));
		assertTrue(html.contains("En ejecución"));
		assertTrue(html.contains("En revisión"));
		assertTrue(html.contains("En corrección"));
		assertTrue(html.contains("Finalizado"));
		assertTrue(html.contains("actual en-revision"));
		assertTrue(html.contains("Control y auditoría"));
		// Etiquetas, fechas y recordatorio
		assertTrue(html.contains("Urgente"));
		assertTrue(html.contains("background:#eb5a46"));
		assertTrue(html.contains("01/10/2026"));
		assertTrue(html.contains("20/10/2026"));
		assertTrue(html.contains("1 día antes"));
		// Checklist con progreso
		assertTrue(html.contains("Revisar objetivos"));
		assertTrue(html.contains("1/2"));
		assertTrue(html.contains("width:50%"));
		// Miembros: responsable, colaborador y candidatos
		assertTrue(html.contains("María Soto"));
		assertTrue(html.contains("Pedro Mora"));
		assertTrue(html.contains("Laura Vargas"));
		// Adjuntos: archivo (descarga interna) y enlace externo
		assertTrue(html.contains("/agenda/tareas/adjuntos/1"));
		assertTrue(html.contains("340 KB"));
		assertTrue(html.contains("href=\"https://www.mep.go.cr/circular\""));
		// Comentarios y actividad; el autor del comentario (usuario 3) ve "Eliminar"
		assertTrue(html.contains("Falta anexar la rúbrica"));
		assertTrue(html.contains("cambió el estado de «Pendiente» a «En revisión»"));
		assertTrue(html.contains("/agenda/tareas/10/detalle/comentarios/1"));
		assertFalse(html.contains("td-error"));

		context.setVariable("error", "El título es obligatorio");
		context.setVariable("usuarioActualId", 99L);
		String conError = templateEngine.process(
				new TemplateSpec("agenda/tareas/detalle", Set.of("detalle-cuerpo"),
						(org.thymeleaf.templatemode.TemplateMode) null, null), context);
		assertTrue(conError.contains("El título es obligatorio"));
		// Un tercero sin permisos de supervisión no ve el botón de eliminar el comentario ajeno
		assertFalse(conError.contains("/agenda/tareas/10/detalle/comentarios/1"));
	}

	@Test
	void inicioMuestraElPanelDeCadaRol() {
		LocalDate hoy = LocalDate.now();
		PanelInicio.Periodo periodo = new PanelInicio.Periodo("III-2026", null, hoy.minusDays(10), hoy.plusDays(20),
				20, 33);
		List<PanelInicio.EventoAgenda> agenda = List.of(
				new PanelInicio.EventoAgenda(hoy, hoy.plusDays(2), null, "Semana de la ciencia", "institucional",
						"Evento Institucional", "https://www.mep.go.cr"),
				new PanelInicio.EventoAgenda(hoy.plusDays(1), null, LocalTime.of(14, 0), "Reunión de nivel",
						"recordatorio", "Recordatorio", null));
		List<PanelInicio.Pendiente> pendientes = List.of(new PanelInicio.Pendiente(
				"Entregas académicas por revisar", "Presentadas por docentes y sin revisión", 3,
				"/entregas-academicas", "info"));
		PanelInicio.Leccion sinLista = new PanelInicio.Leccion(2, LocalTime.of(7, 40), LocalTime.of(8, 20),
				"Matemáticas", "8-2", "Docente de prueba", "Aula 101", false, PanelInicio.Leccion.Estado.TERMINADA);
		PanelInicio.Leccion conLista = new PanelInicio.Leccion(1, LocalTime.of(7, 0), LocalTime.of(7, 40),
				"Ciencias", "8-2", "Docente de prueba", null, true, PanelInicio.Leccion.Estado.TERMINADA);
		PanelInicio.Leccion proxima = new PanelInicio.Leccion(5, LocalTime.of(10, 0), LocalTime.of(10, 40),
				"Inglés", "9-1", "Docente de prueba", null, false, PanelInicio.Leccion.Estado.PROXIMA);

		Context context = new Context();
		context.setVariable("panel", new PanelInicio.Direccion(
				new PanelInicio.AsistenciaHoy(4, 2, 1, 10, 9, List.of(sinLista), 25, true), pendientes, periodo,
				agenda));
		String direccion = templateEngine.process("inicio/paneles/direccion", context);
		assertTrue(direccion.contains("Ausentes sin justificar"));
		assertTrue(direccion.contains("9 de 10"));
		assertTrue(direccion.contains("Lecciones dadas sin lista"));
		assertTrue(direccion.contains("Matemáticas · 8-2"));
		assertTrue(direccion.contains("hx-get=\"/inicio/rendimiento\""));
		assertTrue(direccion.contains("Entregas académicas por revisar"));
		assertTrue(direccion.contains("Semana de la ciencia"));
		assertTrue(direccion.contains("Faltan 20 días"));

		context.setVariable("rendimiento", new PanelInicio.Rendimiento("III-2026", 30, 9,
				List.of(new PanelInicio.EstudianteEnRiesgo(1L, "Ana Mora", "8-2", "AM", "#2d5a87",
						List.of("Matemáticas", "Conducta"), 55.5)),
				List.of(new PanelInicio.SeccionPromedio(80L, "8-2", 68.4, 28, 6)), null));
		String rendimiento = templateEngine.process("inicio/paneles/rendimiento",
				Set.of("rendimiento"), context);
		assertTrue(rendimiento.contains("Ana Mora"));
		assertTrue(rendimiento.contains("8-2 · Matemáticas, Conducta"));
		assertTrue(rendimiento.contains("2 materias"));
		assertTrue(rendimiento.contains("55.5"));
		assertTrue(rendimiento.contains("Y 8 estudiantes más"));
		assertTrue(rendimiento.contains("68.4"));

		context.setVariable("panel", new PanelInicio.Docente(List.of(conLista, sinLista, proxima),
				pendientes, List.of(new PanelInicio.SeccionGuia(80L, "8-2", 28, 3, 1)), periodo, agenda, null));
		String docente = templateEngine.process("inicio/paneles/docente", context);
		assertTrue(docente.contains("3 lecciones en el horario"));
		assertTrue(docente.contains("Lista pasada"));
		assertTrue(docente.contains("Pasar lista"));
		assertTrue(docente.contains("Próxima"));
		assertTrue(docente.contains("Mi sección guía"));
		assertTrue(docente.contains("3 con ausencias"));

		PanelInicio.Estudiante hijo = new PanelInicio.Estudiante(7L, "Diego Ramírez", "1-B", "DR", "#059669",
				72.5, 70, List.of(new PanelInicio.MateriaNota("Matemáticas", 60.0, false),
						new PanelInicio.MateriaNota("Español", 85.0, true)),
				95.0, 2, 1, 1, 0, 1, 0);
		context.setVariable("panel", new PanelInicio.Familia(List.of(hijo), List.of(), periodo, agenda, false));
		String familia = templateEngine.process("inicio/paneles/familia", context);
		assertTrue(familia.contains("Diego Ramírez"));
		assertTrue(familia.contains("72.5"));
		assertTrue(familia.contains("Notas del período · 1 materia bajo 70"));
		assertTrue(familia.contains("Conducta · 1 llamada"));
		assertTrue(familia.contains("Hoy: ausente en 1 lección"));
		assertTrue(familia.contains("Leíste todos los comunicados."));
	}
}
