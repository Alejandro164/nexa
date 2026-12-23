package com.chavescr.nexa.controller;

import com.chavescr.nexa.exception.DireccionNoSeleccionadaException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import com.chavescr.nexa.dto.DatosComplementariosEstudianteDTO;
import com.chavescr.nexa.dto.HaciendaContribuyenteDTO;
import com.chavescr.nexa.entity.DocumentoEstudiante;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;
import com.chavescr.nexa.service.DocumentoEstudianteService;
import com.chavescr.nexa.service.EstudiantePeriodoService;
import com.chavescr.nexa.service.ExpedientePdfService;
import com.chavescr.nexa.service.FamiliaresService;
import com.chavescr.nexa.service.HaciendaService;
import com.chavescr.nexa.service.MatriculaEstudianteService;
import com.chavescr.nexa.service.NotificacionMatriculaService;
import com.chavescr.nexa.service.PersonalService;

@Controller
@RequestMapping("/estudiantes")
public class EstudiantesController {

    private static final String ROL_ESTUDIANTE = "ROLE_ESTUDIANTE";
    private static final String ROL_PADRE = "ROLE_PADRE";
    private static final int TAMANO_PAGINA_DEFECTO = 10;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter FORMATO_FECHA_FICHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired
    private PersonalService personalService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private NivelAcademicoRepository nivelAcademicoRepository;

    @Autowired
    private HaciendaService haciendaService;

    @Autowired
    private MatriculaEstudianteService matriculaEstudianteService;

    @Autowired
    private DocumentoEstudianteService documentoEstudianteService;

    @Autowired
    private NotificacionMatriculaService notificacionMatriculaService;

    @Autowired
    private EstudiantePeriodoService estudiantePeriodoService;

    @Autowired
    private ExpedientePdfService expedientePdfService;

    @Autowired
    private FamiliaresService familiaresService;

    @GetMapping("/familiares")
    public String familiares(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "1") int pagina, @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        int filas = normalizarTamanoPagina(tamano);
        var resultado = familiaresService.listar(requerirDireccion(session), q, Math.max(1, pagina), filas);
        model.addAttribute("encargados", resultado);
        model.addAttribute("pagina", resultado.getNumber() + 1);
        model.addAttribute("tamano", filas);
        model.addAttribute("paginasVisibles", construirPaginasVisibles(resultado.getNumber() + 1, resultado.getTotalPages()));
        model.addAttribute("hayFiltros", !q.isBlank());
        return "estudiantes/familiares/lista :: content";
    }

    @GetMapping("/familiares/{padreId}/disponibles")
    public String estudiantesDisponibles(@PathVariable Long padreId, @RequestParam(defaultValue = "") String buscar,
            Model model, HttpSession session) {
        var opciones = familiaresService.buscarDisponibles(requerirDireccion(session), padreId, buscar);
        model.addAttribute("busquedaCorta", buscar.strip().length() < 2);
        model.addAttribute("opciones", opciones.stream().limit(10).toList());
        model.addAttribute("hayMas", opciones.size() > 10);
        return "estudiantes/familiares/cambio :: opciones";
    }

    @PostMapping("/familiares/{padreId}/cambiar")
    public String cambiarEstudiante(@PathVariable Long padreId,
            @RequestParam(required = false) Long actualId, @RequestParam(required = false) Long nuevoId,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(required = false) Integer tamano, Model model, HttpSession session,
            HttpServletResponse response) {
        try {
            familiaresService.cambiarEstudiante(requerirDireccion(session), padreId, actualId, nuevoId);
        } catch (IllegalArgumentException ex) {
            responderErrorEnModal(response, "#familia-error-" + padreId, ex.getMessage());
            model.addAttribute("error", ex.getMessage());
            return "estudiantes/familiares/cambio :: error";
        }
        notificar(response, "success", "Estudiante vinculado actualizado.");
        return familiares(q, pagina, tamano, model, session);
    }

    // ─── EXPEDIENTES ─────────────────────────────────────────────

    @GetMapping("/expedientes")
    public String expedientes(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarListaExpedientes(model, direccionId, q, campo, periodo, pagina, tamano);
        model.addAttribute("periodos", personalService.listarPeriodosEstudiantes(direccionId));
        return "estudiantes/expedientes/directorio :: content";
    }

    @GetMapping("/expedientes/lista")
    public String expedientesLista(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarListaExpedientes(model, direccionId, q, campo, periodo, pagina, tamano);
        return "estudiantes/expedientes/lista :: content";
    }

    @GetMapping("/expedientes/ficha/{id}")
    public String expedientesFicha(@PathVariable Long id, Model model, HttpSession session,
            HttpServletRequest request) {
        Long direccionId = requerirDireccion(session);
        cargarModeloFicha(model, direccionId, id, request);
        return "estudiantes/expedientes/ficha :: modal";
    }

    @GetMapping("/expedientes/{id}/pdf")
    public ResponseEntity<byte[]> expedientesDescargarPdf(@PathVariable Long id, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        ExpedientePdfService.PdfGenerado pdf = expedientePdfService.generarPdfExpediente(direccionId, id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(pdf.nombreArchivo(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf.contenido());
    }

    @PostMapping("/expedientes/ficha/{id}")
    public String expedientesFichaActualizarCampo(
            @PathVariable Long id,
            @RequestParam String campoEditar,
            @RequestParam(required = false) String valorEditar,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            Long nivelAntes = null;
            if ("gradoIngreso".equals(campoEditar)) {
                Usuario antes = personalService.obtenerPorId(direccionId, id);
                nivelAntes = antes.getNivelAcademico() != null ? antes.getNivelAcademico().getId() : null;
            }
            Usuario actualizado = personalService.actualizarCampoEstudiante(direccionId, id, campoEditar, valorEditar);
            String mensaje = nivelAntes != null && actualizado.getNivelAcademico() == null
                    ? "Nivel al que ingresará actualizado. La sección anterior no correspondía y se quitó."
                    : mensajeCampoActualizado(campoEditar);
            Integer anioVisible = estudiantePeriodoService.anioVisible(direccionId, id);
            StringBuilder trigger = new StringBuilder(
                    "{\"estudianteActualizado\":true,\"notify\":{\"type\":\"success\",\"message\":\""
                            + jsonTexto(mensaje) + "\"}");
            trigger.append(",\"estFichaCampoGuardado\":")
                    .append(estFichaCampoGuardadoJson(direccionId, actualizado, campoEditar, anioVisible));
            if (anioVisible != null) {
                trigger.append(",\"estudianteGuardado\":{\"periodo\":").append(anioVisible).append("}");
            }
            trigger.append("}");
            response.setHeader("HX-Trigger", trigger.toString());
            return "estudiantes/expedientes/ficha :: vacio";
        } catch (Exception e) {
            notificar(response, "error", e.getMessage());
            return "estudiantes/expedientes/ficha :: vacio";
        }
    }

    private void cargarModeloFicha(Model model, Long direccionId, Long id, HttpServletRequest request) {
        Usuario estudiante = personalService.obtenerPorId(direccionId, id);
        String[] partes = partesNombreUsuario(estudiante);
        boolean puedeEditar = request.isUserInRole("ROLE_ADMIN") || request.isUserInRole("ROLE_DIRECTOR");
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
        Integer gradoEfectivo = estudiante.getGradoIngreso() != null
                ? estudiante.getGradoIngreso()
                : (estudiante.getNivelAcademico() != null ? estudiante.getNivelAcademico().getGrado() : null);
        model.addAttribute("estudiante", estudiante);
        model.addAttribute("primerNombre", partes[0]);
        model.addAttribute("segundoNombre", partes[1]);
        model.addAttribute("primerApellido", partes[2]);
        model.addAttribute("segundoApellido", partes[3]);
        model.addAttribute("padres", usuarioRepository.findPadresByEstudianteId(id));
        model.addAttribute("documentos", documentoEstudianteService.listarDeEstudiante(direccionId, id));
        model.addAttribute("historialMatriculas", matriculaEstudianteService.listarHistorialEstudiante(direccionId, id));
        model.addAttribute("niveles", niveles);
        model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, gradoEfectivo));
        model.addAttribute("gradoEfectivo", gradoEfectivo);
        model.addAttribute("puedeEditar", puedeEditar);
        model.addAttribute("anioActual", Year.now().getValue());
        Integer anioSeleccionado = estudiantePeriodoService.anioVisible(direccionId, id);
        model.addAttribute("anioSeleccionado", anioSeleccionado);
        model.addAttribute("aniosTexto", estudiantePeriodoService.texto(direccionId, id));
        model.addAttribute("aniosPeriodo", aniosParaSelector(direccionId, anioSeleccionado));
        cargarMateriasEspecialesFicha(model, direccionId,
                personalService.listarMateriasEspecialesDeEstudiante(direccionId, id));
        model.addAttribute("tabActiva", "general");
    }

    @PostMapping("/expedientes/{id}/materias-especiales")
    public String expedientesAgregarMateriaEspecial(@PathVariable Long id,
            @RequestParam(required = false) Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            personalService.agregarMateriaEspecialEstudiante(direccionId, id, materiaId);
            cargarModeloFicha(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            notificar(response, "success", "Materia especial agregada");
        } catch (Exception e) {
            cargarModeloFicha(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            model.addAttribute("errorFicha", e.getMessage());
        }
        return "estudiantes/expedientes/ficha :: modal";
    }

    @DeleteMapping("/expedientes/{id}/materias-especiales/{materiaId}")
    public String expedientesQuitarMateriaEspecial(@PathVariable Long id, @PathVariable Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            personalService.quitarMateriaEspecialEstudiante(direccionId, id, materiaId);
            cargarModeloFicha(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            notificar(response, "success", "Materia especial quitada");
        } catch (Exception e) {
            cargarModeloFicha(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            model.addAttribute("errorFicha", e.getMessage());
        }
        return "estudiantes/expedientes/ficha :: modal";
    }

    private int anioPorDefecto(Long direccionId) {
        Integer activo = estudiantePeriodoService.anioActivo(direccionId);
        return activo != null ? activo : Year.now().getValue();
    }

    private List<Integer> aniosParaSelector(Long direccionId, Integer anioIncluir) {
        List<Integer> anios = new java.util.ArrayList<>(estudiantePeriodoService.listarAniosConfigurados(direccionId));
        if (anioIncluir != null && !anios.contains(anioIncluir)) {
            anios.add(anioIncluir);
            anios.sort(java.util.Comparator.reverseOrder());
        }
        return anios;
    }

    @GetMapping("/expedientes/form")
    public String expedientesFormCrear(Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Usuario nuevo = new Usuario();
        nuevo.setRoles(java.util.Set.of(personalService.obtenerRolPorNombre(ROL_ESTUDIANTE)));
        nuevo.setNacionalidad("Costa Rica");
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
        Integer anioActivo = estudiantePeriodoService.anioActivo(direccionId);
        model.addAttribute("usuario", nuevo);
        model.addAttribute("anioActual", Year.now().getValue());
        model.addAttribute("anioSeleccionado", anioActivo);
        model.addAttribute("aniosPeriodo", aniosParaSelector(direccionId, anioActivo));
        model.addAttribute("niveles", niveles);
        model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, null));
        model.addAttribute("materiasEspecialesCatalogo", personalService.listarMateriasEspecialesActivas(direccionId));
        model.addAttribute("materiasEspecialesInicialesJson", "[]");
        return "estudiantes/expedientes/formulario :: form-content";
    }

    @GetMapping("/expedientes/form/{id}")
    public String expedientesFormEditar(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Usuario existente = personalService.obtenerPorId(direccionId, id);
        hidratarUsuarioParaVista(existente);
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
        Integer gradoActual = existente.getGradoIngreso() != null
                ? existente.getGradoIngreso()
                : (existente.getNivelAcademico() != null ? existente.getNivelAcademico().getGrado() : null);
        if (existente.getGradoIngreso() == null && gradoActual != null) {
            existente.setGradoIngreso(gradoActual);
        }
        Integer anioSeleccionado = estudiantePeriodoService.anioVisible(direccionId, id);
        model.addAttribute("usuario", existente);
        model.addAttribute("anioActual", Year.now().getValue());
        model.addAttribute("anioSeleccionado", anioSeleccionado);
        model.addAttribute("aniosPeriodo", aniosParaSelector(direccionId, anioSeleccionado));
        model.addAttribute("niveles", niveles);
        model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, gradoActual));
        model.addAttribute("materiasEspecialesCatalogo", personalService.listarMateriasEspecialesActivas(direccionId));
        model.addAttribute("materiasEspecialesInicialesJson",
                aJson(mapearMateriasEspecialesJson(personalService.listarMateriasEspecialesDeEstudiante(direccionId, id))));
        return "estudiantes/expedientes/formulario :: form-content";
    }

    @PostMapping("/expedientes")
    public String expedientesGuardar(
            @RequestParam(required = false) Long id,
            @RequestParam String primerNombre,
            @RequestParam(required = false) String segundoNombre,
            @RequestParam String primerApellido,
            @RequestParam(required = false) String segundoApellido,
            @RequestParam String email,
            @RequestParam String usuario,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String password,
            @RequestParam(defaultValue = "false") boolean activo,
            @RequestParam(required = false) Long nivelId,
            @RequestParam(required = false) Integer anioMatricula,
            @RequestParam(required = false) List<Long> padreIds,
            @RequestParam(required = false) List<Long> documentoIds,
            @RequestParam(required = false) List<Long> materiaEspecialIds,
            @ModelAttribute DatosComplementariosEstudianteDTO datos,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            Usuario guardado = personalService.guardarEstudiante(
                    direccionId, id, primerNombre, segundoNombre, primerApellido, segundoApellido,
                    email, usuario, cedula, password, activo, nivelId, anioMatricula, datos);
            personalService.sincronizarMateriasEspecialesEstudiante(
                    direccionId, guardado.getId(), materiaEspecialIds == null ? List.of() : materiaEspecialIds);
            if (padreIds != null) {
                for (Long padreId : padreIds) {
                    if (padreId != null) {
                        personalService.vincularPadre(direccionId, guardado.getId(), padreId);
                    }
                }
            }
            if (documentoIds != null && !documentoIds.isEmpty()) {
                documentoEstudianteService.vincularAEstudiante(direccionId, guardado.getId(), documentoIds);
            }
            cargarListaExpedientes(model, direccionId, q, campo, periodo, pagina, tamano);
            Integer anioGuardado = anioMatricula != null
                    ? anioMatricula
                    : estudiantePeriodoService.anioVisible(direccionId, guardado.getId());
            if (anioGuardado != null) {
                response.setHeader("HX-Trigger",
                        "{\"estudianteGuardado\":{\"periodo\":" + anioGuardado + "}}");
            }
            return "estudiantes/expedientes/lista :: content";
        } catch (Exception e) {
            response.setHeader("HX-Retarget", "#estudiantes-modal-container");
            response.setHeader("HX-Reswap", "innerHTML");
            Usuario intento = id == null ? new Usuario() : personalService.obtenerPorId(direccionId, id);
            intento.setPrimerNombre(primerNombre);
            intento.setSegundoNombre(segundoNombre);
            intento.setPrimerApellido(primerApellido);
            intento.setSegundoApellido(segundoApellido);
            intento.setEmail(email);
            intento.setUsuario(usuario);
            intento.setCedula(cedula);
            intento.setActivo(activo);
            aplicarIntentoComplementario(intento, datos);
            List<NivelAcademico> niveles = nivelAcademicoRepository
                    .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
            Integer anioIntento = anioMatricula != null
                    ? anioMatricula
                    : estudiantePeriodoService.anioActivo(direccionId);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("anioActual", anioPorDefecto(direccionId));
            model.addAttribute("anioSeleccionado", anioIntento);
            model.addAttribute("aniosPeriodo", aniosParaSelector(direccionId, anioIntento));
            model.addAttribute("usuario", intento);
            model.addAttribute("nivelIdSeleccionado", nivelId);
            model.addAttribute("niveles", niveles);
            model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, intento.getGradoIngreso()));
            model.addAttribute("materiasEspecialesCatalogo", personalService.listarMateriasEspecialesActivas(direccionId));
            cargarSeleccionIntento(model, direccionId, padreIds, documentoIds, materiaEspecialIds);
            return "estudiantes/expedientes/formulario :: form-content";
        }
    }

    @DeleteMapping("/expedientes/{id}")
    public String expedientesDesactivar(
            @PathVariable Long id,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        personalService.desactivar(direccionId, id);
        cargarListaExpedientes(model, direccionId, q, campo, periodo, pagina, tamano);
        response.setHeader("HX-Trigger",
                "{\"notify\":{\"type\":\"success\",\"message\":\"Estudiante desactivado correctamente\"}}");
        return "estudiantes/expedientes/lista :: content";
    }

    @PutMapping("/expedientes/{id}/activo")
    public String expedientesToggleActivo(
            @PathVariable Long id,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        personalService.toggleActivo(direccionId, id);
        cargarListaExpedientes(model, direccionId, q, campo, periodo, pagina, tamano);
        return "estudiantes/expedientes/lista :: content";
    }

    private void cargarListaExpedientes(Model model, Long direccionId, String q, String campo,
            Integer periodo, Integer paginaSolicitada, Integer tamanoSolicitado) {
        String campoNormalizado = PersonalService.normalizarCampoEstudiante(campo);
        List<Usuario> filtrados = personalService.listarEstudiantes(direccionId, q, campoNormalizado, periodo);
        int total = filtrados.size();
        int tamano = normalizarTamanoPagina(tamanoSolicitado);
        int totalPaginas = Math.max(1, (int) Math.ceil((double) total / tamano));
        int pagina = paginaSolicitada == null ? 1 : Math.max(1, Math.min(paginaSolicitada, totalPaginas));

        int inicio = (pagina - 1) * tamano;
        int fin = Math.min(inicio + tamano, total);
        List<Usuario> paginaEstudiantes = inicio >= total ? List.of() : filtrados.subList(inicio, fin);

        boolean hayFiltros = (q != null && !q.isBlank()) || periodo != null;
        model.addAttribute("estudiantes", paginaEstudiantes);
        model.addAttribute("totalEstudiantes", total);
        model.addAttribute("pagina", pagina);
        model.addAttribute("tamano", tamano);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("desde", total == 0 ? 0 : inicio + 1);
        model.addAttribute("hasta", fin);
        model.addAttribute("paginasVisibles", construirPaginasVisibles(pagina, totalPaginas));
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("campo", campoNormalizado);
        model.addAttribute("periodo", periodo);
        model.addAttribute("hayFiltros", hayFiltros);
        model.addAttribute("periodoTexto", estudiantePeriodoService.textos(direccionId));
    }

    // ─── PADRES / ENCARGADOS (COMPARTIDO) ──────────────────────

    @GetMapping("/expedientes/{id}/padres")
    public String padresTab(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("padresVinculados", personalService.listarPadresDe(direccionId, id));
        model.addAttribute("padresBaseUrl", "/estudiantes/expedientes/" + id + "/padres");
        model.addAttribute("padresPanelId", "#estudiante-padres-panel");
        model.addAttribute("padresCountOobId", "estudiante-padres-count-" + id);
        return "estudiantes/expedientes/padres-tab :: content";
    }

    @GetMapping("/buscar-padre")
    @ResponseBody
    public Map<String, Object> buscarPadre(@RequestParam String cedula, HttpSession session) {
        Map<String, Object> resultado = new HashMap<>();
        Long direccionId = direccionId(session);
        Optional<Usuario> padreOpt = direccionId == null ? Optional.empty()
                : personalService.buscarPadrePorCedula(direccionId, cedula.trim());
        if (padreOpt.isPresent()) {
            Usuario padre = padreOpt.get();
            resultado.put("encontrado", true);
            resultado.put("padreId", padre.getId());
            resultado.put("nombre", padre.getNombre());
            resultado.put("email", padre.getEmail() != null ? padre.getEmail() : "");
            resultado.put("cedula", padre.getCedula() != null ? padre.getCedula() : "");
            resultado.put("telefonos", mapearTelefonosJson(padre));
        } else {
            resultado.put("encontrado", false);
        }
        return resultado;
    }

    @PostMapping("/padres/crear-rapido")
    @ResponseBody
    public Map<String, Object> crearPadreRapido(
            @RequestParam String nombre,
            @RequestParam(required = false) String email,
            @RequestParam String usuario,
            @RequestParam(required = false) String cedula,
            @RequestParam String password,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            HttpSession session) {
        Map<String, Object> resultado = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            Long rolPadreId = personalService.obtenerRolPorNombre(ROL_PADRE).getId();
            Usuario nuevoPadre = personalService.guardar(direccionId, null, nombre, email, usuario, cedula,
                    password, true, List.of(rolPadreId));
            if (telefonos != null && !telefonos.isEmpty()) {
                nuevoPadre = personalService.guardarTelefonosPadre(direccionId, nuevoPadre.getId(),
                        telefonos, etiquetasTelefono);
            }
            resultado.put("ok", true);
            resultado.put("id", nuevoPadre.getId());
            resultado.put("nombre", nuevoPadre.getNombre());
            resultado.put("email", nuevoPadre.getEmail() != null ? nuevoPadre.getEmail() : "");
            resultado.put("cedula", nuevoPadre.getCedula() != null ? nuevoPadre.getCedula() : "");
            resultado.put("telefonos", mapearTelefonosJson(nuevoPadre));
        } catch (Exception e) {
            resultado.put("ok", false);
            resultado.put("error", e.getMessage());
        }
        return resultado;
    }

    @PostMapping("/padres/{padreId}/telefonos-rapido")
    @ResponseBody
    public Map<String, Object> actualizarTelefonosPadreRapido(
            @PathVariable Long padreId,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            HttpSession session) {
        Map<String, Object> resultado = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            Usuario actualizado = personalService.guardarTelefonosPadre(direccionId, padreId,
                    telefonos, etiquetasTelefono);
            resultado.put("ok", true);
            resultado.put("id", actualizado.getId());
            resultado.put("telefonos", mapearTelefonosJson(actualizado));
        } catch (Exception e) {
            resultado.put("ok", false);
            resultado.put("error", e.getMessage());
        }
        return resultado;
    }

    @GetMapping("/buscar-hacienda")
    @ResponseBody
    public Map<String, Object> buscarHacienda(@RequestParam String identificacion) {
        Map<String, Object> resultado = new HashMap<>();
        Optional<HaciendaContribuyenteDTO> contribuyente = haciendaService.consultar(identificacion);
        if (contribuyente.isPresent()) {
            resultado.put("encontrado", true);
            resultado.put("nombre", contribuyente.get().getNombre());
        } else {
            resultado.put("encontrado", false);
        }
        return resultado;
    }

    @PostMapping("/expedientes/{id}/padres/vincular")
    public String vincularPadre(@PathVariable Long id, @RequestParam Long padreId, Model model, HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            personalService.vincularPadre(direccionId, id, padreId);
            notificar(response, "success", "Encargado vinculado correctamente");
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-vincular-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
        return padresTab(id, model, session);
    }

    @PostMapping("/expedientes/{id}/padres/crear")
    public String crearYVincularPadre(@PathVariable Long id,
            @RequestParam String nombre,
            @RequestParam(required = false) String email,
            @RequestParam String usuario,
            @RequestParam(required = false) String cedula,
            @RequestParam String password,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            Long rolPadreId = personalService.obtenerRolPorNombre(ROL_PADRE).getId();
            Usuario nuevoPadre = personalService.guardar(direccionId, null, nombre, email, usuario, cedula,
                    password, true, List.of(rolPadreId));
            if (telefonos != null && !telefonos.isEmpty()) {
                personalService.guardarTelefonosPadre(direccionId, nuevoPadre.getId(), telefonos, etiquetasTelefono);
            }
            personalService.vincularPadre(direccionId, id, nuevoPadre.getId());
            notificar(response, "success", "Encargado creado y vinculado correctamente");
            return padresTab(id, model, session);
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-crear-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
    }

    @PostMapping("/expedientes/{id}/padres/{padreId}/editar")
    public String expedientesActualizarPadre(@PathVariable Long id, @PathVariable Long padreId,
            @RequestParam String nombre,
            @RequestParam(required = false) String email,
            @RequestParam String usuario,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            personalService.obtenerPorId(direccionId, id);
            personalService.actualizarPadre(direccionId, padreId, nombre, email, usuario, cedula, password,
                    telefonos, etiquetasTelefono);
            notificar(response, "success", "Encargado actualizado correctamente");
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-editar-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
        return padresTab(id, model, session);
    }

    @DeleteMapping("/expedientes/{id}/padres/{padreId}")
    public String desvincularPadre(@PathVariable Long id, @PathVariable Long padreId, Model model, HttpSession session,
            HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            personalService.desvincularPadre(direccionId, id, padreId);
            notificar(response, "success", "Encargado desvinculado");
        } catch (Exception e) {
            model.addAttribute("errorPadre", e.getMessage());
            notificar(response, "error", e.getMessage());
        }
        return padresTab(id, model, session);
    }

    // ─── MATRÍCULA UNIFICADA (PREMATRÍCULA + MATRÍCULA BORRADOR) ─

    @GetMapping("/matricula")
    public String matricula(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
        model.addAttribute("periodos", matriculaEstudianteService.listarPeriodosAbiertos(direccionId));
        return "estudiantes/matricula/directorio :: content";
    }

    @GetMapping("/matricula/lista")
    public String matriculaLista(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
        return "estudiantes/matricula/lista :: content";
    }

    @GetMapping("/matricula/form")
    public String matriculaFormCrear(
            @RequestParam(required = false) String tipoInicial,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        int anioDefecto = anioPorDefecto(direccionId);
        MatriculaEstudiante nuevo = new MatriculaEstudiante();
        nuevo.setAnioMatricula(anioDefecto);
        nuevo.setNacionalidad("Costa Rica");
        String modo = "PREMATRICULA".equalsIgnoreCase(tipoInicial) ? "PREMATRICULA" : "MATRICULA";
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
        model.addAttribute("registro", nuevo);
        model.addAttribute("tipoRegistro", modo);
        model.addAttribute("anioActual", anioDefecto);
        model.addAttribute("aniosPeriodo", aniosParaSelector(direccionId, anioDefecto));
        model.addAttribute("niveles", niveles);
        model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, null));
        model.addAttribute("materiasEspecialesCatalogo", personalService.listarMateriasEspecialesActivas(direccionId));
        model.addAttribute("materiasEspecialesInicialesJson", "[]");
        return "estudiantes/matricula/formulario :: form-content";
    }

    @GetMapping("/matricula/buscar-prematricula")
    @ResponseBody
    public Map<String, Object> buscarExpedientePorCedula(
            @RequestParam String cedula,
            HttpSession session) {
        Map<String, Object> resultado = new HashMap<>();
        Long direccionId = direccionId(session);
        if (direccionId == null) {
            resultado.put("encontrado", false);
            return resultado;
        }

        Optional<Usuario> estudianteOpt = matriculaEstudianteService.buscarEstudianteParaRenovacion(direccionId, cedula);
        if (estudianteOpt.isPresent()) {
            Usuario u = estudianteOpt.get();
            String[] partes = partesNombreUsuario(u);
            int anioBase = anioPorDefecto(direccionId);
            Integer anioPrevio = estudiantePeriodoService.anioMasReciente(direccionId, u.getId());
            int anioSugerido = (anioPrevio != null && anioPrevio >= anioBase)
                    ? anioPrevio + 1
                    : anioBase;
            Integer gradoPrevio = u.getNivelAcademico() != null
                    ? u.getNivelAcademico().getGrado()
                    : u.getGradoIngreso();
            Integer gradoSugerido = gradoPrevio != null ? Math.min(12, gradoPrevio + 1) : null;

            resultado.put("encontrado", true);
            resultado.put("origen", "EXPEDIENTE");
            resultado.put("id", "");
            resultado.put("estudianteId", u.getId());
            resultado.put("anioAnterior", anioPrevio != null ? anioPrevio : "");
            resultado.put("seccionAnterior", u.getNivelAcademico() != null ? u.getNivelAcademico().getNombreCompleto() : "");
            resultado.put("primerNombre", partes[0] != null ? partes[0] : "");
            resultado.put("segundoNombre", partes[1] != null ? partes[1] : "");
            resultado.put("primerApellido", partes[2] != null ? partes[2] : "");
            resultado.put("segundoApellido", partes[3] != null ? partes[3] : "");
            resultado.put("nombre", u.getNombre() != null ? u.getNombre() : "");
            resultado.put("cedula", u.getCedula() != null ? u.getCedula() : "");
            resultado.put("email", u.getEmail() != null ? u.getEmail() : "");
            resultado.put("usuario", u.getUsuario() != null ? u.getUsuario() : "");
            resultado.put("nivelId", "");
            resultado.put("anioMatricula", anioSugerido);
            resultado.put("tienePassword", true);
            resultado.put("fechaNacimiento", u.getFechaNacimiento() != null ? u.getFechaNacimiento().toString() : "");
            resultado.put("genero", u.getGenero() != null ? u.getGenero() : "");
            resultado.put("nacionalidad", u.getNacionalidad() != null ? u.getNacionalidad() : "Costa Rica");
            resultado.put("telefono", u.getTelefono() != null ? u.getTelefono() : "");
            resultado.put("provincia", u.getProvincia() != null ? u.getProvincia() : "");
            resultado.put("canton", u.getCanton() != null ? u.getCanton() : "");
            resultado.put("distrito", u.getDistrito() != null ? u.getDistrito() : "");
            resultado.put("direccionExacta", u.getDireccionExacta() != null ? u.getDireccionExacta() : "");
            resultado.put("gradoIngreso", gradoSugerido != null ? String.valueOf(gradoSugerido) : "");
            resultado.put("aproboPruebaEstandarizada", u.getAproboPruebaEstandarizada() != null ? u.getAproboPruebaEstandarizada() : "");
            resultado.put("esPlanNacional", u.getEsPlanNacional() != null ? String.valueOf(u.getEsPlanNacional()) : "");
            resultado.put("centroProcedencia", u.getCentroProcedencia() != null ? u.getCentroProcedencia() : "");
            resultado.put("autorizaUsoImagen", u.getAutorizaUsoImagen() != null ? String.valueOf(u.getAutorizaUsoImagen()) : "");
            resultado.put("poseeApoyoCurricular", u.getPoseeApoyoCurricular() != null ? String.valueOf(u.getPoseeApoyoCurricular()) : "");
            resultado.put("becado", u.getBecado() != null ? String.valueOf(u.getBecado()) : "");
            resultado.put("enfermedad", u.getEnfermedad() != null ? u.getEnfermedad() : "");
            resultado.put("medicamentos", u.getMedicamentos() != null ? u.getMedicamentos() : "");
            resultado.put("numeroPoliza", u.getNumeroPoliza() != null ? u.getNumeroPoliza() : "");
            resultado.put("polizaRige", u.getPolizaRige() != null ? u.getPolizaRige().toString() : "");
            resultado.put("polizaVence", u.getPolizaVence() != null ? u.getPolizaVence().toString() : "");
            resultado.put("padres", mapearPadresJson(usuarioRepository.findPadresByEstudianteId(u.getId())));
            resultado.put("documentos", documentoEstudianteService.listarDeEstudianteEnDireccionOpcional(direccionId, u.getId())
                    .stream().map(EstudiantesController::mapearDocumentoJson).toList());
            resultado.put("materiasEspeciales", mapearMateriasEspecialesJson(
                    u.getMateriasEspeciales().stream()
                            .filter(m -> m.getDireccion() != null && direccionId.equals(m.getDireccion().getId()))
                            .sorted(java.util.Comparator.comparing(Materia::getNombre, String.CASE_INSENSITIVE_ORDER))
                            .toList()));
            return resultado;
        }

        resultado.put("encontrado", false);
        return resultado;
    }

    private static List<Map<String, Object>> mapearPadresJson(List<Usuario> padres) {
        return padres.stream().map(p -> {
            Map<String, Object> pm = new HashMap<>();
            pm.put("id", p.getId());
            pm.put("nombre", p.getNombre() != null ? p.getNombre() : "");
            pm.put("email", p.getEmail() != null ? p.getEmail() : "");
            pm.put("cedula", p.getCedula() != null ? p.getCedula() : "");
            pm.put("telefonos", mapearTelefonosJson(p));
            return pm;
        }).toList();
    }

    private static List<Map<String, String>> mapearTelefonosJson(Usuario usuario) {
        return usuario.getTelefonosVisibles().stream().map(t -> {
            Map<String, String> tm = new HashMap<>();
            tm.put("numero", t.getNumero() != null ? t.getNumero() : "");
            tm.put("etiqueta", t.getEtiqueta() != null && !t.getEtiqueta().isBlank() ? t.getEtiqueta() : "Celular");
            return tm;
        }).toList();
    }

    @PostMapping("/matricula")
    public String matriculaGuardar(
            @RequestParam(required = false) Long prematriculaId,
            @RequestParam(required = false) Long estudianteId,
            @RequestParam(defaultValue = "MATRICULA") String tipoRegistro,
            @RequestParam(defaultValue = "borrador") String accion,
            @RequestParam String primerNombre,
            @RequestParam(required = false) String segundoNombre,
            @RequestParam String primerApellido,
            @RequestParam(required = false) String segundoApellido,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String usuario,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) Long nivelId,
            @RequestParam(required = false) Integer anioMatricula,
            @RequestParam(defaultValue = "true") boolean activo,
            @RequestParam(required = false) List<Long> padreIds,
            @RequestParam(required = false) List<Long> documentoIds,
            @RequestParam(required = false) List<Long> materiaEspecialIds,
            @ModelAttribute DatosComplementariosEstudianteDTO datos,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        List<Long> padres = padreIds == null ? List.of() : padreIds;
        List<Long> materiasEspeciales = materiaEspecialIds == null ? List.of() : materiaEspecialIds;
        String accionNorm = accion == null ? "" : accion.trim().toLowerCase();
        try {
            if ("prematricula".equals(accionNorm)) {
                MatriculaEstudiante pre = matriculaEstudianteService.guardarPrematricula(
                        direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre, primerApellido, segundoApellido,
                        cedula, email, usuario, password, nivelId, anioMatricula, activo, padres, datos, documentoIds,
                        materiasEspeciales);
                documentoEstudianteService.vincularAMatricula(direccionId, pre.getId(), documentoIds);
                cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
                String msg = prematriculaId != null
                        ? "Prematrícula actualizada correctamente"
                        : (pre.esRenovacion()
                                ? "Prematrícula de renovación guardada correctamente"
                                : "Prematrícula guardada correctamente");
                response.setHeader("HX-Trigger",
                        "{\"matriculaGuardada\":{\"periodo\":" + pre.getAnioMatricula()
                                + "},\"notify\":{\"type\":\"success\",\"message\":\"" + msg + "\"}}");
            } else if ("completar".equalsIgnoreCase(accion)) {
                boolean esRenovacion = estudianteId != null;
                if (!esRenovacion && prematriculaId != null) {
                    esRenovacion = matriculaEstudianteService.obtenerAbierto(direccionId, prematriculaId).esRenovacion();
                }
                Usuario estudiante = matriculaEstudianteService.completarDesdeFormulario(
                        direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre, primerApellido, segundoApellido,
                        cedula, email, usuario, password, nivelId, anioMatricula, activo, padres, datos, documentoIds,
                        materiasEspeciales);
                documentoEstudianteService.vincularAEstudiante(direccionId, estudiante.getId(), documentoIds);
                cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
                Integer periodoCompletado = anioMatricula != null
                        ? anioMatricula
                        : estudiantePeriodoService.anioVisible(direccionId, estudiante.getId());
                StringBuilder trigger = new StringBuilder("{\"estudianteActualizado\":true");
                if (periodoCompletado != null) {
                    trigger.append(",\"estudianteGuardado\":{\"periodo\":").append(periodoCompletado).append("}");
                }
                trigger.append(",\"abrirModalMatriculaCompletada\":{\"estudianteId\":")
                        .append(estudiante.getId())
                        .append(",\"renovacion\":").append(esRenovacion);
                if (periodoCompletado != null) {
                    trigger.append(",\"periodo\":").append(periodoCompletado);
                }
                trigger.append("}}");
                response.setHeader("HX-Trigger", trigger.toString());
            } else {
                boolean esBorradorPrematricula = "PREMATRICULA".equalsIgnoreCase(tipoRegistro);
                MatriculaEstudiante borrador = matriculaEstudianteService.guardarBorrador(
                        direccionId, prematriculaId, estudianteId, primerNombre, segundoNombre, primerApellido, segundoApellido,
                        cedula, email, usuario, password, nivelId, anioMatricula, activo, padres, datos,
                        esBorradorPrematricula, materiasEspeciales);
                documentoEstudianteService.vincularAMatricula(direccionId, borrador.getId(), documentoIds);
                cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
                String msg = esBorradorPrematricula
                        ? "Prematrícula guardada en borrador"
                        : "Matrícula guardada en borrador";
                response.setHeader("HX-Trigger",
                        "{\"matriculaGuardada\":{\"periodo\":" + borrador.getAnioMatricula()
                                + "},\"abrirModalFaltantesBorrador\":{\"id\":" + borrador.getId()
                                + "},\"notify\":{\"type\":\"success\",\"message\":\"" + msg + "\"}}");
            }
            return "estudiantes/matricula/lista :: content";
        } catch (Exception e) {
            response.setHeader("HX-Retarget", "#matricula-modal-container");
            response.setHeader("HX-Reswap", "innerHTML");
            MatriculaEstudiante intento = construirIntento(
                    primerNombre, segundoNombre, primerApellido, segundoApellido,
                    cedula, email, usuario, anioMatricula, activo);
            aplicarIntentoComplementario(intento, datos);
            List<NivelAcademico> niveles = nivelAcademicoRepository
                    .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("registro", intento);
            model.addAttribute("tipoRegistro", "PREMATRICULA".equalsIgnoreCase(tipoRegistro) ? "PREMATRICULA" : "MATRICULA");
            model.addAttribute("prematriculaId", prematriculaId);
            model.addAttribute("estudianteId", estudianteId);
            model.addAttribute("nivelIdSeleccionado", nivelId);
            int anioDefecto = anioPorDefecto(direccionId);
            model.addAttribute("anioActual", anioDefecto);
            model.addAttribute("aniosPeriodo", aniosParaSelector(
                    direccionId, intento.getAnioMatricula() != null ? intento.getAnioMatricula() : anioDefecto));
            model.addAttribute("niveles", niveles);
            model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, intento.getGradoIngreso()));
            model.addAttribute("materiasEspecialesCatalogo", personalService.listarMateriasEspecialesActivas(direccionId));
            cargarSeleccionIntento(model, direccionId, padreIds, documentoIds, materiaEspecialIds);
            if (prematriculaId != null) {
                try {
                    MatriculaEstudiante existente = matriculaEstudianteService.obtenerAbierto(direccionId, prematriculaId);
                    model.addAttribute("tienePassword", existente.tienePassword() || existente.getEstudiante() != null);
                    model.addAttribute("origenConsulta",
                            existente.esBorradorPrematricula() ? "BORRADOR_PREMATRICULA"
                                    : (existente.esBorrador() ? "BORRADOR" : "PREMATRICULA"));
                } catch (Exception ignorado) {
                    model.addAttribute("origenConsulta", estudianteId != null ? "EXPEDIENTE" : "");
                }
            } else if (estudianteId != null) {
                model.addAttribute("tienePassword", true);
                model.addAttribute("origenConsulta", "EXPEDIENTE");
            }
            return "estudiantes/matricula/formulario :: form-content";
        }
    }

    @GetMapping("/matricula/ficha/{id}")
    public String matriculaFicha(@PathVariable Long id, Model model, HttpSession session, HttpServletRequest request) {
        Long direccionId = requerirDireccion(session);
        cargarModeloFichaMatricula(model, direccionId, id, request);
        return "estudiantes/matricula/ficha :: modal";
    }

    @GetMapping("/matricula/{id}/pdf")
    public ResponseEntity<byte[]> matriculaDescargarPdf(@PathVariable Long id, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        ExpedientePdfService.PdfGenerado pdf = expedientePdfService.generarPdfMatricula(direccionId, id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(pdf.nombreArchivo(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf.contenido());
    }

    @PostMapping("/matricula/ficha/{id}")
    public String matriculaFichaActualizar(
            @PathVariable Long id,
            @RequestParam String campoEditar,
            @RequestParam(required = false) String valorEditar,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            boolean teniaSeccion = false;
            if ("gradoIngreso".equals(campoEditar)) {
                teniaSeccion = matriculaEstudianteService.obtenerAbierto(direccionId, id).getNivelAcademico() != null;
            }
            MatriculaEstudiante actualizado = matriculaEstudianteService.actualizarCampo(
                    direccionId, id, campoEditar, valorEditar);
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", resolverTabFicha(campoEditar));
            String mensaje = teniaSeccion && actualizado.getNivelAcademico() == null
                    ? "Nivel al que ingresará actualizado. La sección se quitó porque no corresponde al nuevo nivel."
                    : mensajeCampoActualizado(campoEditar);
            response.setHeader("HX-Trigger",
                    "{\"matriculaActualizada\":true,\"matriculaGuardada\":{\"periodo\":"
                            + actualizado.getAnioMatricula()
                            + "},\"notify\":{\"type\":\"success\",\"message\":\"" + jsonTexto(mensaje) + "\"}}");
            return "estudiantes/matricula/ficha :: modal";
        } catch (Exception e) {
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", resolverTabFicha(campoEditar));
            model.addAttribute("errorFicha", e.getMessage());
            model.addAttribute("campoError", campoEditar);
            model.addAttribute("valorError", valorEditar != null ? valorEditar : "");
            return "estudiantes/matricula/ficha :: modal";
        }
    }

    @PostMapping("/matricula/{id}/completar")
    public String matriculaCompletarDesdeFicha(
            @PathVariable Long id,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            MatriculaEstudiante antes = matriculaEstudianteService.obtenerAbierto(direccionId, id);
            if (antes.esBorradorPrematricula()) {
                matriculaEstudianteService.completarPrematriculaBorrador(direccionId, id);
                response.setHeader("HX-Trigger",
                        "{\"matriculaActualizada\":true,\"cerrarFichaMatricula\":true"
                                + ",\"notify\":{\"type\":\"success\",\"message\":\"Prematrícula completada correctamente\"}}");
                return "estudiantes/matricula/ficha :: vacio";
            }
            boolean eraRenovacion = antes.esRenovacion();
            Integer periodoCompletado = antes.getAnioMatricula();
            Usuario estudiante = matriculaEstudianteService.completarRegistro(direccionId, id);
            if (periodoCompletado == null) {
                periodoCompletado = estudiantePeriodoService.anioVisible(direccionId, estudiante.getId());
            }
            StringBuilder trigger = new StringBuilder(
                    "{\"matriculaActualizada\":true,\"estudianteActualizado\":true,\"cerrarFichaMatricula\":true");
            if (periodoCompletado != null) {
                trigger.append(",\"estudianteGuardado\":{\"periodo\":").append(periodoCompletado).append("}");
            }
            trigger.append(",\"abrirModalMatriculaCompletada\":{\"estudianteId\":")
                    .append(estudiante.getId())
                    .append(",\"renovacion\":").append(eraRenovacion);
            if (periodoCompletado != null) {
                trigger.append(",\"periodo\":").append(periodoCompletado);
            }
            trigger.append("}}");
            response.setHeader("HX-Trigger", trigger.toString());
            return "estudiantes/matricula/ficha :: vacio";
        } catch (Exception e) {
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("errorFicha", e.getMessage());
            return "estudiantes/matricula/ficha :: modal";
        }
    }

    @GetMapping("/matricula/confirmacion-completada/{estudianteId}")
    public String matriculaConfirmacionCompletada(
            @PathVariable Long estudianteId,
            @RequestParam(defaultValue = "false") boolean renovacion,
            @RequestParam(required = false) Integer periodo,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        Usuario estudiante = personalService.obtenerPorId(direccionId, estudianteId);
        Integer periodoVisible = periodo != null
                ? periodo
                : estudiantePeriodoService.anioVisible(direccionId, estudianteId);
        String seccionTexto = null;
        if (estudiante.getNivelAcademico() != null) {
            seccionTexto = estudiante.getNivelAcademico().getNombreCompleto();
        } else if (estudiante.getGradoIngreso() != null) {
            seccionTexto = estudiante.getGradoIngreso() + "°";
        }
        List<String> partesSubtitulo = new ArrayList<>();
        if (estudiante.getCedula() != null && !estudiante.getCedula().isBlank()) {
            partesSubtitulo.add(estudiante.getCedula());
        }
        if (periodoVisible != null) {
            partesSubtitulo.add("Período " + periodoVisible);
        }
        model.addAttribute("estudiante", estudiante);
        model.addAttribute("renovacion", renovacion);
        model.addAttribute("periodo", periodoVisible);
        model.addAttribute("seccionTexto", seccionTexto);
        model.addAttribute("subtitulo", String.join(" · ", partesSubtitulo));
        return "estudiantes/matricula/confirmar-completada :: modal";
    }

    @GetMapping("/matricula/{id}/modal-faltantes")
    public String matriculaModalFaltantes(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean desdeFicha,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        NotificacionMatriculaService.ResumenFaltantes resumen = notificacionMatriculaService
                .obtenerResumenFaltantes(direccionId, id);
        model.addAttribute("registro", resumen.matricula());
        model.addAttribute("faltantes", resumen.faltantes());
        model.addAttribute("correosEncargados", resumen.correosEncargados());
        model.addAttribute("telefonosEncargados", resumen.telefonosEncargados());
        model.addAttribute("desdeFicha", desdeFicha);
        return "estudiantes/matricula/notificar-faltantes :: modal";
    }

    @PostMapping("/matricula/{id}/notificar-faltantes")
    @ResponseBody
    public Map<String, Object> matriculaNotificarFaltantes(
            @PathVariable Long id,
            @RequestParam String canal,
            @RequestParam(required = false) List<String> correos,
            @RequestParam(required = false) String correoManual,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) String telefonoManual,
            HttpSession session) {
        Map<String, Object> res = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            String msg = notificacionMatriculaService.notificarFaltantes(
                    direccionId, id, canal, correos, correoManual, telefonos, telefonoManual);
            res.put("ok", true);
            res.put("message", msg);
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        return res;
    }

    @PutMapping("/matricula/{id}/activo")
    public String matriculaToggleActivo(
            @PathVariable Long id,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        matriculaEstudianteService.toggleActivo(direccionId, id);
        cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
        return "estudiantes/matricula/lista :: content";
    }

    @DeleteMapping("/matricula/{id}")
    public String matriculaEliminar(
            @PathVariable Long id,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String campo,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer periodo,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        matriculaEstudianteService.eliminar(direccionId, id);
        cargarListaMatricula(model, direccionId, tipo, q, campo, periodo, pagina, tamano);
        response.setHeader("HX-Trigger",
                "{\"notify\":{\"type\":\"success\",\"message\":\"Registro eliminado correctamente\"}}");
        return "estudiantes/matricula/lista :: content";
    }

    // ─── PADRES EN DETALLE DE MATRÍCULA / PREMATRÍCULA ─────────

    @GetMapping("/matricula/{id}/padres")
    public String matriculaPadresTab(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        model.addAttribute("padresVinculados", matriculaEstudianteService.listarPadresDe(direccionId, id));
        model.addAttribute("padresBaseUrl", "/estudiantes/matricula/" + id + "/padres");
        model.addAttribute("padresPanelId", "#matricula-padres-panel");
        model.addAttribute("padresCountOobId", "matricula-padres-count-" + id);
        return "estudiantes/expedientes/padres-tab :: content";
    }

    @PostMapping("/matricula/{id}/padres/vincular")
    public String matriculaVincularPadre(@PathVariable Long id, @RequestParam Long padreId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            matriculaEstudianteService.vincularPadre(direccionId, id, padreId);
            notificar(response, "success", "Encargado vinculado correctamente");
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-vincular-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
        return matriculaPadresTab(id, model, session);
    }

    @PostMapping("/matricula/{id}/padres/crear")
    public String matriculaCrearYVincularPadre(@PathVariable Long id,
            @RequestParam String nombre, @RequestParam(required = false) String email, @RequestParam String usuario,
            @RequestParam(required = false) String cedula, @RequestParam String password,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            Long rolPadreId = personalService.obtenerRolPorNombre(ROL_PADRE).getId();
            Usuario nuevoPadre = personalService.guardar(direccionId, null, nombre, email, usuario, cedula,
                    password, true, List.of(rolPadreId));
            if (telefonos != null && !telefonos.isEmpty()) {
                personalService.guardarTelefonosPadre(direccionId, nuevoPadre.getId(), telefonos, etiquetasTelefono);
            }
            matriculaEstudianteService.vincularPadre(direccionId, id, nuevoPadre.getId());
            notificar(response, "success", "Encargado creado y vinculado correctamente");
            return matriculaPadresTab(id, model, session);
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-crear-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
    }

    @PostMapping("/matricula/{id}/padres/{padreId}/editar")
    public String matriculaActualizarPadre(@PathVariable Long id, @PathVariable Long padreId,
            @RequestParam String nombre,
            @RequestParam(required = false) String email,
            @RequestParam String usuario,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) List<String> telefonos,
            @RequestParam(required = false) List<String> etiquetasTelefono,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            matriculaEstudianteService.obtenerAbierto(direccionId, id);
            personalService.actualizarPadre(direccionId, padreId, nombre, email, usuario, cedula, password,
                    telefonos, etiquetasTelefono);
            notificar(response, "success", "Encargado actualizado correctamente");
        } catch (Exception e) {
            responderErrorEnModal(response, "#est-padre-editar-error", e.getMessage());
            model.addAttribute("errorPadre", e.getMessage());
            return "estudiantes/expedientes/padres-tab :: error-linea";
        }
        return matriculaPadresTab(id, model, session);
    }

    @DeleteMapping("/matricula/{id}/padres/{padreId}")
    public String matriculaDesvincularPadre(@PathVariable Long id, @PathVariable Long padreId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            matriculaEstudianteService.desvincularPadre(direccionId, id, padreId);
            notificar(response, "success", "Encargado desvinculado");
        } catch (Exception e) {
            model.addAttribute("errorPadre", e.getMessage());
            notificar(response, "error", e.getMessage());
        }
        return matriculaPadresTab(id, model, session);
    }

    // ─── DOCUMENTOS (COMPARTIDO: CREACIÓN, MATRÍCULA Y EXPEDIENTES) ─

    @GetMapping("/documentos/{docId}/descargar")
    public ResponseEntity<Resource> descargarDocumento(@PathVariable Long docId, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        DocumentoEstudianteService.ArchivoDescarga descarga = documentoEstudianteService.prepararDescarga(direccionId, docId);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(descarga.contentType());
        } catch (Exception e) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(descarga.documento().getNombreDescarga(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(mediaType)
                .body(new FileSystemResource(descarga.rutaFisica()));
    }

    @PostMapping("/documentos/subir-rapido")
    @ResponseBody
    public Map<String, Object> subirDocumentoRapido(
            @RequestParam String nombre,
            @RequestParam MultipartFile archivo,
            HttpSession session) {
        Map<String, Object> res = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            DocumentoEstudiante doc = documentoEstudianteService.subirTemporal(direccionId, nombre, archivo);
            res.put("ok", true);
            res.putAll(mapearDocumentoJson(doc));
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        return res;
    }

    @PostMapping("/documentos/{docId}/editar-rapido")
    @ResponseBody
    public Map<String, Object> editarDocumentoRapido(
            @PathVariable Long docId,
            @RequestParam String nombre,
            @RequestParam(required = false) MultipartFile archivo,
            HttpSession session) {
        Map<String, Object> res = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            DocumentoEstudiante doc = documentoEstudianteService.modificar(direccionId, docId, nombre, archivo);
            res.put("ok", true);
            res.putAll(mapearDocumentoJson(doc));
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        return res;
    }

    @DeleteMapping("/documentos/{docId}/rapido")
    @ResponseBody
    public Map<String, Object> eliminarDocumentoRapido(@PathVariable Long docId, HttpSession session) {
        Map<String, Object> res = new HashMap<>();
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.eliminar(direccionId, docId);
            res.put("ok", true);
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        return res;
    }

    @GetMapping("/matricula/{id}/documentos")
    public String matriculaDocumentosTab(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarModeloDocumentosTab(model,
                documentoEstudianteService.listarDeMatricula(direccionId, id),
                "/estudiantes/matricula/" + id + "/documentos",
                "#matricula-documentos-panel",
                "matricula-doc-count-" + id);
        return "estudiantes/components/documentos-tab :: content";
    }

    @PostMapping("/matricula/{id}/documentos")
    public String matriculaSubirDocumento(
            @PathVariable Long id,
            @RequestParam String nombre,
            @RequestParam MultipartFile archivo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.subirParaMatricula(direccionId, id, nombre, archivo);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento subido correctamente\"}}");
        } catch (Exception e) {
            return errorDocumentoEnModal(response, model, "#est-doc-subir-error", e.getMessage());
        }
        return matriculaDocumentosTab(id, model, session);
    }

    @PostMapping("/matricula/{id}/documentos/{docId}")
    public String matriculaModificarDocumento(
            @PathVariable Long id,
            @PathVariable Long docId,
            @RequestParam String nombre,
            @RequestParam(required = false) MultipartFile archivo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.modificar(direccionId, docId, nombre, archivo);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento actualizado correctamente\"}}");
        } catch (Exception e) {
            return errorDocumentoEnModal(response, model, "#est-doc-editar-error", e.getMessage());
        }
        return matriculaDocumentosTab(id, model, session);
    }

    @DeleteMapping("/matricula/{id}/documentos/{docId}")
    public String matriculaEliminarDocumento(
            @PathVariable Long id,
            @PathVariable Long docId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.eliminar(direccionId, docId);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento eliminado\"}}");
        } catch (Exception e) {
            model.addAttribute("errorDocumento", e.getMessage());
            notificar(response, "error", e.getMessage());
        }
        return matriculaDocumentosTab(id, model, session);
    }

    @GetMapping("/expedientes/{id}/documentos")
    public String expedientesDocumentosTab(@PathVariable Long id, Model model, HttpSession session) {
        Long direccionId = requerirDireccion(session);
        cargarModeloDocumentosTab(model,
                documentoEstudianteService.listarDeEstudiante(direccionId, id),
                "/estudiantes/expedientes/" + id + "/documentos",
                "#estudiante-documentos-panel",
                "estudiante-doc-count-" + id);
        return "estudiantes/components/documentos-tab :: content";
    }

    @PostMapping("/expedientes/{id}/documentos")
    public String expedientesSubirDocumento(
            @PathVariable Long id,
            @RequestParam String nombre,
            @RequestParam MultipartFile archivo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.subirParaEstudiante(direccionId, id, nombre, archivo);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento subido correctamente\"}}");
        } catch (Exception e) {
            return errorDocumentoEnModal(response, model, "#est-doc-subir-error", e.getMessage());
        }
        return expedientesDocumentosTab(id, model, session);
    }

    @PostMapping("/expedientes/{id}/documentos/{docId}")
    public String expedientesModificarDocumento(
            @PathVariable Long id,
            @PathVariable Long docId,
            @RequestParam String nombre,
            @RequestParam(required = false) MultipartFile archivo,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.modificar(direccionId, docId, nombre, archivo);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento actualizado correctamente\"}}");
        } catch (Exception e) {
            return errorDocumentoEnModal(response, model, "#est-doc-editar-error", e.getMessage());
        }
        return expedientesDocumentosTab(id, model, session);
    }

    @DeleteMapping("/expedientes/{id}/documentos/{docId}")
    public String expedientesEliminarDocumento(
            @PathVariable Long id,
            @PathVariable Long docId,
            Model model, HttpSession session, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            documentoEstudianteService.eliminar(direccionId, docId);
            response.setHeader("HX-Trigger",
                    "{\"notify\":{\"type\":\"success\",\"message\":\"Documento eliminado\"}}");
        } catch (Exception e) {
            model.addAttribute("errorDocumento", e.getMessage());
            notificar(response, "error", e.getMessage());
        }
        return expedientesDocumentosTab(id, model, session);
    }

    private static void cargarModeloDocumentosTab(Model model, List<DocumentoEstudiante> documentos,
            String baseUrl, String panelId, String countOobId) {
        model.addAttribute("documentosLista", documentos);
        model.addAttribute("docsBaseUrl", baseUrl);
        model.addAttribute("docsPanelId", panelId);
        model.addAttribute("docsCountOobId", countOobId);
    }

    private static Map<String, Object> mapearDocumentoJson(DocumentoEstudiante doc) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", doc.getId());
        m.put("nombre", doc.getNombre() != null ? doc.getNombre() : "");
        m.put("nombreArchivo", doc.getNombreArchivo() != null ? doc.getNombreArchivo() : "");
        m.put("extension", doc.getExtension() != null ? doc.getExtension().toUpperCase() : "");
        m.put("tamanoLegible", doc.getTamanoLegible());
        return m;
    }

    // ─── HELPERS ───────────────────────────────────────────────

    private void cargarListaMatricula(Model model, Long direccionId, String tipo, String q, String campo,
            Integer periodo, Integer paginaSolicitada, Integer tamanoSolicitado) {
        String campoNormalizado = PersonalService.normalizarCampoEstudiante(campo);
        String tipoNormalizado = MatriculaEstudianteService.normalizarFiltroTipo(tipo);
        List<MatriculaEstudiante> filtrados = matriculaEstudianteService.listarUnificado(
                direccionId, tipoNormalizado, q, campoNormalizado, periodo);
        int total = filtrados.size();
        int tamano = normalizarTamanoPagina(tamanoSolicitado);
        int totalPaginas = Math.max(1, (int) Math.ceil((double) total / tamano));
        int pagina = paginaSolicitada == null ? 1 : Math.max(1, Math.min(paginaSolicitada, totalPaginas));

        int inicio = (pagina - 1) * tamano;
        int fin = Math.min(inicio + tamano, total);
        List<MatriculaEstudiante> paginaRegistros = inicio >= total ? List.of() : filtrados.subList(inicio, fin);

        boolean hayFiltros = (q != null && !q.isBlank()) || !tipoNormalizado.isEmpty() || periodo != null;
        model.addAttribute("registros", paginaRegistros);
        model.addAttribute("totalRegistros", total);
        model.addAttribute("pagina", pagina);
        model.addAttribute("tamano", tamano);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("desde", total == 0 ? 0 : inicio + 1);
        model.addAttribute("hasta", fin);
        model.addAttribute("paginasVisibles", construirPaginasVisibles(pagina, totalPaginas));
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("campo", campoNormalizado);
        model.addAttribute("tipo", tipoNormalizado);
        model.addAttribute("periodo", periodo);
        model.addAttribute("hayFiltros", hayFiltros);
    }

    private void cargarModeloFichaMatricula(Model model, Long direccionId, Long id, HttpServletRequest request) {
        MatriculaEstudiante registro = matriculaEstudianteService.obtenerAbierto(direccionId, id);
        String[] partes = partesNombreMatricula(registro);
        boolean puedeEditar = request.isUserInRole("ROLE_ADMIN") || request.isUserInRole("ROLE_DIRECTOR");
        boolean esPrematricula = registro.esPrematriculaCompleta();
        boolean esBorrador = registro.esBorrador();
        boolean esBorradorPrematricula = registro.esBorradorPrematricula();
        boolean esBorradorMatricula = registro.esBorradorMatricula();
        List<NivelAcademico> niveles = nivelAcademicoRepository
                .findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
        Integer gradoEfectivo = registro.getGradoIngreso() != null
                ? registro.getGradoIngreso()
                : (registro.getNivelAcademico() != null ? registro.getNivelAcademico().getGrado() : null);
        model.addAttribute("registro", registro);
        model.addAttribute("primerNombre", partes[0]);
        model.addAttribute("segundoNombre", partes[1]);
        model.addAttribute("primerApellido", partes[2]);
        model.addAttribute("segundoApellido", partes[3]);
        model.addAttribute("padres", matriculaEstudianteService.listarPadresDe(direccionId, id));
        model.addAttribute("documentos", documentoEstudianteService.listarDeMatricula(direccionId, id));
        model.addAttribute("esPrematricula", esPrematricula);
        model.addAttribute("esBorrador", esBorrador);
        model.addAttribute("esBorradorPrematricula", esBorradorPrematricula);
        model.addAttribute("esBorradorMatricula", esBorradorMatricula);
        model.addAttribute("niveles", niveles);
        model.addAttribute("gradosDisponibles", extraerGradosDisponibles(niveles, gradoEfectivo));
        model.addAttribute("gradoEfectivo", gradoEfectivo);
        int anioDefecto = anioPorDefecto(direccionId);
        model.addAttribute("puedeEditar", puedeEditar);
        model.addAttribute("anioActual", anioDefecto);
        model.addAttribute("aniosPeriodo", aniosParaSelector(
                direccionId, registro.getAnioMatricula() != null ? registro.getAnioMatricula() : anioDefecto));
        cargarMateriasEspecialesFicha(model, direccionId,
                matriculaEstudianteService.listarMateriasEspecialesDe(direccionId, id));
        model.addAttribute("tabActiva", "general");
    }

    @PostMapping("/matricula/{id}/materias-especiales")
    public String matriculaAgregarMateriaEspecial(@PathVariable Long id,
            @RequestParam(required = false) Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            matriculaEstudianteService.agregarMateriaEspecial(direccionId, id, materiaId);
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            notificar(response, "success", "Materia especial agregada");
        } catch (Exception e) {
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            model.addAttribute("errorFicha", e.getMessage());
        }
        return "estudiantes/matricula/ficha :: modal";
    }

    @DeleteMapping("/matricula/{id}/materias-especiales/{materiaId}")
    public String matriculaQuitarMateriaEspecial(@PathVariable Long id, @PathVariable Long materiaId,
            Model model, HttpSession session, HttpServletRequest request, HttpServletResponse response) {
        Long direccionId = requerirDireccion(session);
        try {
            matriculaEstudianteService.quitarMateriaEspecial(direccionId, id, materiaId);
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            notificar(response, "success", "Materia especial quitada");
        } catch (Exception e) {
            cargarModeloFichaMatricula(model, direccionId, id, request);
            model.addAttribute("tabActiva", "academica");
            model.addAttribute("errorFicha", e.getMessage());
        }
        return "estudiantes/matricula/ficha :: modal";
    }

    private static List<Integer> extraerGradosDisponibles(List<NivelAcademico> niveles, Integer gradoActual) {
        TreeSet<Integer> grados = new TreeSet<>();
        if (niveles != null) {
            for (NivelAcademico n : niveles) {
                if (n.getGrado() != null) {
                    grados.add(n.getGrado());
                }
            }
        }
        if (grados.isEmpty()) {
            for (int g = 1; g <= 12; g++) {
                grados.add(g);
            }
        }
        if (gradoActual != null) {
            grados.add(gradoActual);
        }
        return new ArrayList<>(grados);
    }

    private static final Set<String> CAMPOS_TAB_ACADEMICA = Set.of(
            "gradoIngreso", "nivelId", "aproboPruebaEstandarizada", "esPlanNacional", "centroProcedencia",
            "autorizaUsoImagen", "poseeApoyoCurricular", "becado", "enfermedad", "medicamentos",
            "numeroPoliza", "polizaRige", "polizaVence");

    private String estFichaCampoGuardadoJson(Long direccionId, Usuario actualizado, String campoEditar,
            Integer anioVisible) {
        String campo = campoEditar == null ? "" : campoEditar.trim();
        Map<String, String> valores = new LinkedHashMap<>();
        Map<String, String> visibles = new LinkedHashMap<>();
        valores.put(campo, valorCanonicoCampoEstudiante(actualizado, campo, anioVisible));
        visibles.put(campo, textoVisibleCampoEstudiante(direccionId, actualizado, campo, anioVisible));
        switch (campo) {
            case "provincia" -> {
                valores.put("canton", "");
                visibles.put("canton", "—");
                valores.put("distrito", "");
                visibles.put("distrito", "—");
            }
            case "canton" -> {
                valores.put("distrito", "");
                visibles.put("distrito", "—");
            }
            case "gradoIngreso" -> {
                if (actualizado.getNivelAcademico() == null) {
                    valores.put("nivelId", "");
                    visibles.put("nivelId", "—");
                }
            }
            case "nivelId" -> {
                valores.put("gradoIngreso", valorCanonicoCampoEstudiante(actualizado, "gradoIngreso", anioVisible));
                visibles.put("gradoIngreso",
                        textoVisibleCampoEstudiante(direccionId, actualizado, "gradoIngreso", anioVisible));
            }
            default -> {
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("campo", campo);
        payload.put("valores", valores);
        payload.put("visibles", visibles);
        if ("primerNombre".equals(campo) || "segundoNombre".equals(campo)
                || "primerApellido".equals(campo) || "segundoApellido".equals(campo) || "nombre".equals(campo)) {
            payload.put("titulo", nuloVacio(actualizado.getNombre()));
        }
        if ("activo".equals(campo)) {
            payload.put("subtitulo",
                    Boolean.TRUE.equals(actualizado.getActivo()) ? "Expediente activo" : "Expediente inactivo");
        }
        try {
            return JSON.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private static String valorCanonicoCampoEstudiante(Usuario u, String campo, Integer anioVisible) {
        return switch (campo) {
            case "primerNombre" -> nuloVacio(u.getPrimerNombre());
            case "segundoNombre" -> nuloVacio(u.getSegundoNombre());
            case "primerApellido" -> nuloVacio(u.getPrimerApellido());
            case "segundoApellido" -> nuloVacio(u.getSegundoApellido());
            case "nombre" -> nuloVacio(u.getNombre());
            case "cedula" -> nuloVacio(u.getCedula());
            case "email" -> nuloVacio(u.getEmail());
            case "usuario" -> nuloVacio(u.getUsuario());
            case "nivelId" -> u.getNivelAcademico() != null ? String.valueOf(u.getNivelAcademico().getId()) : "";
            case "gradoIngreso" -> {
                Integer grado = gradoEfectivoEstudiante(u);
                yield grado != null ? String.valueOf(grado) : "";
            }
            case "fechaNacimiento" -> u.getFechaNacimiento() != null ? u.getFechaNacimiento().toString() : "";
            case "genero" -> nuloVacio(u.getGenero());
            case "nacionalidad" -> nuloVacio(u.getNacionalidad());
            case "telefono" -> nuloVacio(u.getTelefono());
            case "provincia" -> nuloVacio(u.getProvincia());
            case "canton" -> nuloVacio(u.getCanton());
            case "distrito" -> nuloVacio(u.getDistrito());
            case "direccionExacta" -> nuloVacio(u.getDireccionExacta());
            case "aproboPruebaEstandarizada" -> nuloVacio(u.getAproboPruebaEstandarizada());
            case "esPlanNacional" -> u.getEsPlanNacional() != null ? String.valueOf(u.getEsPlanNacional()) : "";
            case "centroProcedencia" -> nuloVacio(u.getCentroProcedencia());
            case "autorizaUsoImagen" -> u.getAutorizaUsoImagen() != null ? String.valueOf(u.getAutorizaUsoImagen()) : "";
            case "poseeApoyoCurricular" -> u.getPoseeApoyoCurricular() != null
                    ? String.valueOf(u.getPoseeApoyoCurricular()) : "";
            case "becado" -> u.getBecado() != null ? String.valueOf(u.getBecado()) : "";
            case "enfermedad" -> nuloVacio(u.getEnfermedad());
            case "medicamentos" -> nuloVacio(u.getMedicamentos());
            case "numeroPoliza" -> nuloVacio(u.getNumeroPoliza());
            case "polizaRige" -> u.getPolizaRige() != null ? u.getPolizaRige().toString() : "";
            case "polizaVence" -> u.getPolizaVence() != null ? u.getPolizaVence().toString() : "";
            case "anioMatricula" -> anioVisible != null ? String.valueOf(anioVisible) : "";
            case "activo" -> Boolean.TRUE.equals(u.getActivo()) ? "true" : "false";
            case "password" -> "";
            default -> "";
        };
    }

    private String textoVisibleCampoEstudiante(Long direccionId, Usuario u, String campo, Integer anioVisible) {
        return switch (campo) {
            case "fechaNacimiento" -> u.getFechaNacimiento() != null
                    ? u.getFechaNacimiento().format(FORMATO_FECHA_FICHA) : "—";
            case "polizaRige" -> u.getPolizaRige() != null ? u.getPolizaRige().format(FORMATO_FECHA_FICHA) : "—";
            case "polizaVence" -> u.getPolizaVence() != null ? u.getPolizaVence().format(FORMATO_FECHA_FICHA) : "—";
            case "anioMatricula" -> {
                String texto = estudiantePeriodoService.texto(direccionId, u.getId());
                yield texto != null ? texto : "—";
            }
            case "activo" -> Boolean.TRUE.equals(u.getActivo()) ? "Activo" : "Inactivo";
            case "gradoIngreso" -> {
                Integer grado = gradoEfectivoEstudiante(u);
                yield grado != null ? grado + "°" : "—";
            }
            case "nivelId" -> u.getNivelAcademico() != null ? u.getNivelAcademico().getNombreCompleto() : "—";
            case "esPlanNacional" -> textoVisibleBooleano(u.getEsPlanNacional());
            case "autorizaUsoImagen" -> textoVisibleBooleano(u.getAutorizaUsoImagen());
            case "poseeApoyoCurricular" -> textoVisibleBooleano(u.getPoseeApoyoCurricular());
            case "becado" -> textoVisibleBooleano(u.getBecado());
            case "password" -> "••••••••";
            default -> {
                String valor = valorCanonicoCampoEstudiante(u, campo, anioVisible);
                yield valor.isBlank() ? "—" : valor;
            }
        };
    }

    private static String textoVisibleBooleano(Boolean valor) {
        return valor == null ? "—" : (valor ? "Sí" : "No");
    }

    private static Integer gradoEfectivoEstudiante(Usuario u) {
        if (u.getGradoIngreso() != null) {
            return u.getGradoIngreso();
        }
        return u.getNivelAcademico() != null ? u.getNivelAcademico().getGrado() : null;
    }

    private static String nuloVacio(String valor) {
        return valor == null ? "" : valor;
    }

    private static String resolverTabFicha(String campoEditar) {
        return campoEditar != null && CAMPOS_TAB_ACADEMICA.contains(campoEditar.trim()) ? "academica" : "general";
    }

    private static String mensajeCampoActualizado(String campo) {
        if (campo == null) {
            return "Cambio guardado";
        }
        return switch (campo.trim()) {
            case "primerNombre" -> "Primer nombre actualizado";
            case "segundoNombre" -> "Segundo nombre actualizado";
            case "primerApellido" -> "Primer apellido actualizado";
            case "segundoApellido" -> "Segundo apellido actualizado";
            case "cedula" -> "Cédula actualizada";
            case "email" -> "Correo electrónico actualizado";
            case "usuario" -> "Usuario actualizado";
            case "password" -> "Contraseña actualizada";
            case "nivelId" -> "Sección actualizada";
            case "gradoIngreso" -> "Nivel al que ingresará actualizado";
            case "anioMatricula" -> "Período actualizado";
            case "activo" -> "Estado actualizado";
            case "fechaNacimiento" -> "Fecha de nacimiento actualizada";
            case "genero" -> "Género actualizado";
            case "nacionalidad" -> "Nacionalidad actualizada";
            case "telefono" -> "Número celular actualizado";
            case "provincia" -> "Provincia actualizada";
            case "canton" -> "Cantón actualizado";
            case "distrito" -> "Distrito actualizado";
            case "direccionExacta" -> "Dirección exacta actualizada";
            case "aproboPruebaEstandarizada" -> "Prueba estandarizada actualizada";
            case "esPlanNacional" -> "Plan nacional actualizado";
            case "centroProcedencia" -> "Centro educativo de procedencia actualizado";
            case "autorizaUsoImagen" -> "Autorización de uso de imagen actualizada";
            case "poseeApoyoCurricular" -> "Apoyo curricular actualizado";
            case "becado" -> "Condición de becado actualizada";
            case "enfermedad" -> "Enfermedad actualizada";
            case "medicamentos" -> "Medicamentos actualizados";
            case "numeroPoliza" -> "N° de póliza actualizado";
            case "polizaRige" -> "Fecha de inicio de póliza actualizada";
            case "polizaVence" -> "Fecha de vencimiento de póliza actualizada";
            default -> "Cambio guardado";
        };
    }

    private static void aplicarIntentoComplementario(Usuario u, DatosComplementariosEstudianteDTO d) {
        if (d == null) {
            return;
        }
        u.setFechaNacimiento(d.getFechaNacimiento());
        u.setGenero(d.getGenero());
        u.setNacionalidad(d.getNacionalidad());
        u.setTelefono(d.getTelefono());
        u.setProvincia(d.getProvincia());
        u.setCanton(d.getCanton());
        u.setDistrito(d.getDistrito());
        u.setDireccionExacta(d.getDireccionExacta());
        u.setGradoIngreso(d.getGradoIngreso());
        u.setAproboPruebaEstandarizada(d.getAproboPruebaEstandarizada());
        u.setEsPlanNacional(d.getEsPlanNacional());
        u.setCentroProcedencia(d.getCentroProcedencia());
        u.setAutorizaUsoImagen(d.getAutorizaUsoImagen());
        u.setPoseeApoyoCurricular(d.getPoseeApoyoCurricular());
        u.setBecado(d.getBecado());
        u.setEnfermedad(d.getEnfermedad());
        u.setMedicamentos(d.getMedicamentos());
        u.setNumeroPoliza(d.getNumeroPoliza());
        u.setPolizaRige(d.getPolizaRige());
        u.setPolizaVence(d.getPolizaVence());
    }

    private static void aplicarIntentoComplementario(MatriculaEstudiante m, DatosComplementariosEstudianteDTO d) {
        if (d == null) {
            return;
        }
        m.setFechaNacimiento(d.getFechaNacimiento());
        m.setGenero(d.getGenero());
        m.setNacionalidad(d.getNacionalidad());
        m.setTelefono(d.getTelefono());
        m.setProvincia(d.getProvincia());
        m.setCanton(d.getCanton());
        m.setDistrito(d.getDistrito());
        m.setDireccionExacta(d.getDireccionExacta());
        m.setGradoIngreso(d.getGradoIngreso());
        m.setAproboPruebaEstandarizada(d.getAproboPruebaEstandarizada());
        m.setEsPlanNacional(d.getEsPlanNacional());
        m.setCentroProcedencia(d.getCentroProcedencia());
        m.setAutorizaUsoImagen(d.getAutorizaUsoImagen());
        m.setPoseeApoyoCurricular(d.getPoseeApoyoCurricular());
        m.setBecado(d.getBecado());
        m.setEnfermedad(d.getEnfermedad());
        m.setMedicamentos(d.getMedicamentos());
        m.setNumeroPoliza(d.getNumeroPoliza());
        m.setPolizaRige(d.getPolizaRige());
        m.setPolizaVence(d.getPolizaVence());
    }

    private static String[] partesNombreUsuario(Usuario u) {
        if (u == null) {
            return new String[] { "", null, "", null };
        }
        if (u.getPrimerNombre() != null && !u.getPrimerNombre().isBlank()) {
            return new String[] { u.getPrimerNombre(), u.getSegundoNombre(), u.getPrimerApellido(), u.getSegundoApellido() };
        }
        return PersonalService.descomponerNombre(u.getNombre());
    }

    private static String[] partesNombreMatricula(MatriculaEstudiante m) {
        if (m == null) {
            return new String[] { "", null, "", null };
        }
        if (m.getPrimerNombre() != null && !m.getPrimerNombre().isBlank()) {
            return new String[] { m.getPrimerNombre(), m.getSegundoNombre(), m.getPrimerApellido(), m.getSegundoApellido() };
        }
        return PersonalService.descomponerNombre(m.getNombre());
    }

    private static void hidratarUsuarioParaVista(Usuario u) {
        if (u.getPrimerNombre() == null && u.getNombre() != null && !u.getNombre().isBlank()) {
            String[] p = PersonalService.descomponerNombre(u.getNombre());
            u.setPrimerNombre(p[0]);
            u.setSegundoNombre(p[1]);
            u.setPrimerApellido(p[2]);
            u.setSegundoApellido(p[3]);
        }
    }

    private static MatriculaEstudiante construirIntento(String primerNombre, String segundoNombre,
            String primerApellido, String segundoApellido, String cedula, String email, String usuario,
            Integer anioMatricula, boolean activo) {
        MatriculaEstudiante m = new MatriculaEstudiante();
        m.setPrimerNombre(primerNombre);
        m.setSegundoNombre(segundoNombre);
        m.setPrimerApellido(primerApellido);
        m.setSegundoApellido(segundoApellido);
        m.setCedula(cedula);
        m.setEmail(email);
        m.setUsuario(usuario);
        m.setAnioMatricula(anioMatricula != null ? anioMatricula : Year.now().getValue());
        m.setActivo(activo);
        return m;
    }

    private static int normalizarTamanoPagina(Integer tamano) {
        if (tamano == null) {
            return TAMANO_PAGINA_DEFECTO;
        }
        return switch (tamano) {
            case 10, 25, 50 -> tamano;
            default -> TAMANO_PAGINA_DEFECTO;
        };
    }

    private static List<Integer> construirPaginasVisibles(int actual, int totalPaginas) {
        List<Integer> paginas = new ArrayList<>();
        if (totalPaginas <= 7) {
            for (int i = 1; i <= totalPaginas; i++) {
                paginas.add(i);
            }
            return paginas;
        }
        paginas.add(1);
        if (actual > 3) {
            paginas.add(-1);
        }
        int rangoInicio = Math.max(2, actual - 1);
        int rangoFin = Math.min(totalPaginas - 1, actual + 1);
        for (int i = rangoInicio; i <= rangoFin; i++) {
            paginas.add(i);
        }
        if (actual < totalPaginas - 2) {
            paginas.add(-1);
        }
        paginas.add(totalPaginas);
        return paginas;
    }

    private Long direccionId(HttpSession session) {
        return (Long) session.getAttribute("SESSION_DIRECCION_ID");
    }

    private Long requerirDireccion(HttpSession session) {
        Long id = direccionId(session);
        if (id == null) {
            throw new DireccionNoSeleccionadaException();
        }
        return id;
    }

    private void cargarSeleccionIntento(Model model, Long direccionId, List<Long> padreIds, List<Long> documentoIds,
            List<Long> materiaEspecialIds) {
        List<Usuario> padres = new ArrayList<>();
        if (padreIds != null) {
            for (Long padreId : padreIds) {
                personalService.obtenerEncargadoDeInstitucion(direccionId, padreId).ifPresent(padres::add);
            }
        }
        model.addAttribute("padresInicialesJson", aJson(mapearPadresJson(padres)));
        model.addAttribute("documentosInicialesJson", aJson(documentoEstudianteService.listarPorIds(direccionId, documentoIds)
                .stream().map(EstudiantesController::mapearDocumentoJson).toList()));
        model.addAttribute("materiasEspecialesInicialesJson",
                aJson(mapearMateriasEspecialesJson(personalService.listarMateriasEspecialesPorIds(direccionId, materiaEspecialIds))));
    }

    private void cargarMateriasEspecialesFicha(Model model, Long direccionId, List<Materia> asignadas) {
        List<Materia> catalogo = personalService.listarMateriasEspecialesActivas(direccionId);
        Set<Long> asignadasIds = asignadas.stream()
                .map(Materia::getId)
                .collect(java.util.stream.Collectors.toSet());
        List<Materia> disponibles = catalogo.stream()
                .filter(m -> !asignadasIds.contains(m.getId()))
                .toList();
        model.addAttribute("materiasEspecialesCatalogo", catalogo);
        model.addAttribute("materiasEspecialesAsignadas", asignadas);
        model.addAttribute("materiasEspecialesDisponibles", disponibles);
    }

    private static List<Map<String, Object>> mapearMateriasEspecialesJson(List<Materia> materias) {
        return materias.stream().map(m -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", m.getId());
            item.put("nombre", m.getNombre() != null ? m.getNombre() : "");
            item.put("color", m.getColor() != null ? m.getColor() : "#2d5a87");
            return item;
        }).toList();
    }

    private static String aJson(Object valor) {
        try {
            return JSON.writeValueAsString(valor == null ? List.of() : valor);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    private static String jsonTexto(String valor) {
        String texto = valor == null || valor.isBlank() ? "No se pudo completar la acción." : valor;
        return texto.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", " ").replace("\n", " ");
    }

    private static void notificar(HttpServletResponse response, String tipo, String mensaje) {
        response.setHeader("HX-Trigger",
                "{\"notify\":{\"type\":\"" + ("error".equals(tipo) ? "error" : "success")
                        + "\",\"message\":\"" + jsonTexto(mensaje) + "\"}}");
    }

    private static void responderErrorEnModal(HttpServletResponse response, String targetId, String mensaje) {
        response.setHeader("HX-Retarget", targetId);
        response.setHeader("HX-Reswap", "innerHTML");
        response.setHeader("HX-Trigger",
                "{\"notify\":{\"type\":\"error\",\"message\":\"" + jsonTexto(mensaje) + "\"}}");
    }

    private static String errorDocumentoEnModal(HttpServletResponse response, Model model, String targetId, String mensaje) {
        responderErrorEnModal(response, targetId, mensaje);
        model.addAttribute("errorDocumento", mensaje);
        return "estudiantes/components/documentos-tab :: error-linea";
    }
}
