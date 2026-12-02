package com.chavescr.nexa.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ComunicadosVista;
import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.FilaEntregaAcademica;
import com.chavescr.nexa.dto.MensajeriaVista;
import com.chavescr.nexa.entity.NubeNodo;
import com.chavescr.nexa.entity.Oficio;
import com.chavescr.nexa.entity.RegimenDisciplinario;
import com.chavescr.nexa.entity.RetiroEstudiante;
import com.chavescr.nexa.entity.Solicitud;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.entity.Visita;
import com.chavescr.nexa.service.EntregaAcademicaService.FiltroEntregas;

/**
 * Entregas, comunicación, oficios, personal, contacto, régimen, solicitudes, portería y Nube.
 * Cada herramienta usa el servicio de esa pantalla y el mismo rol.
 */
@Service
public class AsistenteRestoHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_FILAS = 40;

    private final EntregaAcademicaService entregaAcademicaService;
    private final MensajeriaService mensajeriaService;
    private final ComunicadoService comunicadoService;
    private final OficioService oficioService;
    private final PersonalService personalService;
    private final RegimenDisciplinarioService regimenDisciplinarioService;
    private final SolicitudService solicitudService;
    private final VisitaService visitaService;
    private final RetiroEstudianteService retiroEstudianteService;
    private final NubeNodoService nubeNodoService;

    public AsistenteRestoHerramientas(EntregaAcademicaService entregaAcademicaService,
            MensajeriaService mensajeriaService, ComunicadoService comunicadoService, OficioService oficioService,
            PersonalService personalService, RegimenDisciplinarioService regimenDisciplinarioService,
            SolicitudService solicitudService, VisitaService visitaService,
            RetiroEstudianteService retiroEstudianteService, NubeNodoService nubeNodoService) {
        this.entregaAcademicaService = entregaAcademicaService;
        this.mensajeriaService = mensajeriaService;
        this.comunicadoService = comunicadoService;
        this.oficioService = oficioService;
        this.personalService = personalService;
        this.regimenDisciplinarioService = regimenDisciplinarioService;
        this.solicitudService = solicitudService;
        this.visitaService = visitaService;
        this.retiroEstudianteService = retiroEstudianteService;
        this.nubeNodoService = nubeNodoService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(entregas(), mensajes(), comunicados(), oficios(), contacto(), personal(), regimen(),
                solicitudes(), visitas(), retiros(), nube());
    }

    private HerramientaAsistente entregas() {
        return AsistenteApoyo.lectura("entregas_academicas",
                "Entregas académicas que esta persona ve: nombre, tipo, plazo, docente y estado. "
                        + "El docente ve las suyas; la dirección, las de todos.",
                Map.of("pendientes", AsistenteApoyo.prop("boolean", "true para las pendientes, false para las realizadas.")),
                List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    boolean pendientes = entrada.get("pendientes") == null || Boolean.TRUE.equals(entrada.get("pendientes"))
                            || "true".equalsIgnoreCase(String.valueOf(entrada.get("pendientes")));
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (FilaEntregaAcademica fila : entregaAcademicaService.listar(ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), pendientes, FiltroEntregas.ninguno(), 1).getFilas()) {
                        filas.add(AsistenteApoyo.mapa(
                                "entrega", fila.getEntrega() == null ? "" : fila.getEntrega().getNombre(),
                                "tipo", fila.getEntrega() == null || fila.getEntrega().getTipo() == null ? ""
                                        : fila.getEntrega().getTipo().name(),
                                "fin", fila.getEntrega() == null ? null : fila.getEntrega().getFechaFin(),
                                "docente", fila.getDocente() == null ? "" : fila.getDocente().getNombre(),
                                "estado", fila.getEstadoEtiqueta()));
                    }
                    return AsistenteApoyo.mapa("entregas", filas);
                });
    }

    private HerramientaAsistente mensajes() {
        return AsistenteApoyo.lectura("mensajes",
                "Conversaciones de Comunicación: con quién, el anticipo y los no leídos. "
                        + "Con conversacion_id devuelve el texto de los mensajes, no los archivos.",
                Map.of("conversacion_id", AsistenteApoyo.prop("integer", "Id de la conversación, si ya se conoce.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    Long conversacionId = AsistenteApoyo.numero(entrada.get("conversacion_id"));
                    if (conversacionId == null) {
                        List<Map<String, Object>> filas = new ArrayList<>();
                        for (MensajeriaVista.Resumen resumen : mensajeriaService.listar(ctx.usuarioId(),
                                ctx.direccionId())) {
                            if (filas.size() >= MAX_FILAS) {
                                break;
                            }
                            filas.add(AsistenteApoyo.mapa("id", resumen.id(), "nombre", resumen.nombre(), "rol",
                                    resumen.rol(), "preview", resumen.preview(), "hora", resumen.hora(), "no_leidos",
                                    resumen.noLeidos()));
                        }
                        return AsistenteApoyo.mapa("conversaciones", filas);
                    }
                    MensajeriaVista.Hilo hilo = mensajeriaService.abrir(conversacionId, ctx.usuarioId(),
                            ctx.direccionId());
                    List<Map<String, Object>> mensajes = new ArrayList<>();
                    for (MensajeriaVista.Mensaje mensaje : hilo.mensajes()) {
                        if (mensajes.size() >= MAX_FILAS) {
                            break;
                        }
                        mensajes.add(AsistenteApoyo.mapa("autor", mensaje.autor(), "hora", mensaje.hora(), "texto",
                                mensaje.texto(), "archivo", mensaje.archivo() == null ? "" : mensaje.archivo().nombre()));
                    }
                    return AsistenteApoyo.mapa("con", hilo.nombre(), "mensajes", mensajes);
                });
    }

    private HerramientaAsistente comunicados() {
        return AsistenteApoyo.lectura("comunicados",
                "Comunicados que esta persona puede leer: número, asunto, fecha y si está sin leer. "
                        + "La dirección puede pedir los de otra persona por nombre.",
                Map.of("nombre", AsistenteApoyo.prop("string", "Persona, solo si eres dirección.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    String clave = "PERSONA-" + ctx.usuarioId();
                    String nombre = AsistenteApoyo.texto(entrada.get("nombre"));
                    if (nombre != null && ctx.esGestionEscolar()) {
                        List<ComunicadosVista.Persona> personas = comunicadoService.buscarPersonas(ctx.direccionId(),
                                nombre);
                        if (personas.isEmpty()) {
                            throw new ErrorHerramienta("No hay una persona con ese nombre en los comunicados.");
                        }
                        clave = "PERSONA-" + personas.get(0).id();
                    }
                    ComunicadosVista.Panel panel = comunicadoService.panel(clave, ctx.direccionId(), ctx.usuarioId(),
                            ctx.esGestionEscolar(), null, null, null);
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (ComunicadosVista.Oficio oficio : panel.oficios()) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("numero", oficio.numero(), "asunto", oficio.asunto(), "cuando",
                                oficio.cuando(), "sin_leer", oficio.nuevo(), "archivo",
                                oficio.archivo() == null ? "" : oficio.archivo().nombre()));
                    }
                    return AsistenteApoyo.mapa("titulo", panel.titulo(), "sin_leer", panel.sinLeer(), "comunicados",
                            filas);
                });
    }

    private HerramientaAsistente oficios() {
        return AsistenteApoyo.lectura("oficios",
                "Documentos oficiales de la dirección: número, asunto, estado y fecha. No devuelve el archivo.",
                Map.of("filtro", AsistenteApoyo.prop("string", "Texto del número o del asunto.")),
                List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Oficio oficio : oficioService.listar(ctx.direccionId(),
                            AsistenteApoyo.texto(entrada.get("filtro")))) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("numero", oficio.getNumero(), "circular",
                                oficio.getNumeroCircular(), "asunto", oficio.getAsunto(), "estado", oficio.getEstado(),
                                "fecha", oficio.getFecha()));
                    }
                    return AsistenteApoyo.mapa("oficios", filas);
                });
    }

    private HerramientaAsistente contacto() {
        return AsistenteApoyo.lectura("contacto",
                "Directorio de Contacto: nombre, rol, correo y teléfono de estudiantes, padres o docentes. "
                        + "Solo quien abre Contacto. El correo y el teléfono se dicen solo si la pregunta los pide.",
                Map.of(
                        "rol", AsistenteApoyo.prop("string", "estudiante, padre o docente."),
                        "nombre", AsistenteApoyo.prop("string", "Parte del nombre.")),
                List.of("rol"),
                ctx -> ctx.esGestionEscolar() || ctx.esDocente(),
                (entrada, ctx) -> {
                    String rol = AsistenteApoyo.texto(entrada.get("rol"));
                    String rolNorm = rol == null ? "" : AsistenteApoyo.normalizar(rol);
                    String rolNombre = switch (rolNorm) {
                        case "estudiante", "estudiantes", "alumno", "alumnos" -> "ROLE_ESTUDIANTE";
                        case "padre", "padres", "encargado", "encargados", "familia", "familias" -> "ROLE_PADRE";
                        case "docente", "docentes", "profesor", "profesores", "profe", "profes" -> "ROLE_DOCENTE";
                        default -> throw new ErrorHerramienta("El rol debe ser estudiante, padre o docente.");
                    };
                    String nombre = AsistenteApoyo.texto(entrada.get("nombre"));
                    List<Usuario> personas = nombre == null
                            ? personalService.listarPorRol(ctx.direccionId(), rolNombre)
                            : personalService.listarPorRol(ctx.direccionId(), rolNombre, nombre);
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Usuario persona : personas) {
                        if (filas.size() >= 30) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("nombre", persona.getNombre(), "rol", rol, "email",
                                persona.getEmail(), "telefono", persona.getTelefono()));
                    }
                    return AsistenteApoyo.mapa("personas", filas);
                });
    }

    private HerramientaAsistente personal() {
        return AsistenteApoyo.lectura("personal",
                "Personas de Estudiantes, Docentes o Acción de personal: nombre y si están activas. "
                        + "Solo administración y dirección.",
                Map.of(
                        "rol", AsistenteApoyo.prop("string", "estudiante, docente, padre o personal."),
                        "nombre", AsistenteApoyo.prop("string", "Parte del nombre.")),
                List.of("rol"),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    String rol = AsistenteApoyo.texto(entrada.get("rol"));
                    String pedido = rol == null ? "" : AsistenteApoyo.normalizar(rol);
                    String nombre = AsistenteApoyo.texto(entrada.get("nombre"));
                    List<Usuario> personas;
                    if ("personal".equals(pedido) || "funcionarios".equals(pedido) || "funcionario".equals(pedido)
                            || "staff".equals(pedido)) {
                        personas = personalService.listarTodos(ctx.direccionId()).stream()
                                .filter(persona -> persona.getRoles() != null && persona.getRoles().stream()
                                        .anyMatch(asignado -> asignado.getNombre() != null
                                                && !asignado.getNombre().equals("ROLE_ESTUDIANTE")
                                                && !asignado.getNombre().equals("ROLE_PADRE")))
                                .filter(persona -> nombre == null
                                        || AsistenteApoyo.normalizar(persona.getNombre()).contains(AsistenteApoyo.normalizar(nombre)))
                                .toList();
                    } else {
                        String rolNombre = switch (pedido) {
                            case "estudiante", "estudiantes", "alumno", "alumnos" -> "ROLE_ESTUDIANTE";
                            case "docente", "docentes", "profesor", "profesores", "profe", "profes" -> "ROLE_DOCENTE";
                            case "padre", "padres", "encargado", "encargados", "familia", "familias" -> "ROLE_PADRE";
                            default -> throw new ErrorHerramienta(
                                    "El rol debe ser estudiante, docente, padre o personal.");
                        };
                        personas = nombre == null
                                ? personalService.listarPorRol(ctx.direccionId(), rolNombre)
                                : personalService.listarPorRol(ctx.direccionId(), rolNombre, nombre);
                    }
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Usuario persona : personas) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("nombre", persona.getNombre(), "activo", persona.getActivo()));
                    }
                    return AsistenteApoyo.mapa("personas", filas);
                });
    }

    private HerramientaAsistente regimen() {
        return AsistenteApoyo.lectura("regimen_disciplinario",
                "Régimen disciplinario de la dirección: tipo, motivo, descripción, estado y funcionario.",
                Map.of(), List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (RegimenDisciplinario regimen : regimenDisciplinarioService.listarTodos(ctx.direccionId())) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("tipo", String.valueOf(regimen.getTipo()), "motivo",
                                regimen.getMotivo(), "descripcion", regimen.getDescripcion(), "estado",
                                String.valueOf(regimen.getEstado()), "funcionario",
                                regimen.getFuncionario() == null ? "" : regimen.getFuncionario().getNombre()));
                    }
                    return AsistenteApoyo.mapa("casos", filas);
                });
    }

    private HerramientaAsistente solicitudes() {
        return AsistenteApoyo.lectura("solicitudes",
                "Solicitudes de la dirección: tipo, estado, detalle, fecha y estudiante.",
                Map.of(), List.of(),
                ContextoAsistente::esStaffEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Solicitud solicitud : solicitudService.listarPorDireccion(ctx.direccionId())) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("tipo", String.valueOf(solicitud.getTipo()), "estado",
                                String.valueOf(solicitud.getEstado()), "detalle", solicitud.getDetalle(), "fecha",
                                solicitud.getFechaSolicitud(), "estudiante",
                                solicitud.getEstudiante() == null ? "" : solicitud.getEstudiante().getNombre()));
                    }
                    return AsistenteApoyo.mapa("solicitudes", filas);
                });
    }

    private HerramientaAsistente visitas() {
        return AsistenteApoyo.lectura("visitas",
                "Visitas de control de acceso: visitante, estado y horas. Sin el documento de identidad.",
                Map.of(
                        "desde", AsistenteApoyo.prop("string", "Fecha inicial AAAA-MM-DD. Sin indicarla, hoy."),
                        "hasta", AsistenteApoyo.prop("string", "Fecha final AAAA-MM-DD.")),
                List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    LocalDate desde = AsistenteApoyo.fecha(entrada.get("desde"));
                    LocalDate hasta = AsistenteApoyo.fecha(entrada.get("hasta"));
                    List<Visita> visitas = desde == null
                            ? visitaService.obtenerVisitasDelDia(ctx.direccionId())
                            : visitaService.obtenerVisitasPorRango(ctx.direccionId(), desde,
                                    hasta == null ? desde : hasta);
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (Visita visita : visitas) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("visitante", visita.getNombreVisitante(), "estado",
                                String.valueOf(visita.getEstado()), "ingreso", visita.getFechaHoraIngreso(), "salida",
                                visita.getFechaHoraSalida(), "destino", String.valueOf(visita.getTipoDestinatario())));
                    }
                    return AsistenteApoyo.mapa("visitas", filas);
                });
    }

    private HerramientaAsistente retiros() {
        return AsistenteApoyo.lectura("retiros_del_dia",
                "Retiros de estudiantes pedidos hoy: estudiante, estado y hora de la solicitud.",
                Map.of(), List.of(),
                ContextoAsistente::esGestionEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (RetiroEstudiante retiro : retiroEstudianteService.obtenerRetirosDelDia(ctx.direccionId())) {
                        filas.add(AsistenteApoyo.mapa("estudiante",
                                retiro.getEstudiante() == null ? "" : retiro.getEstudiante().getNombre(), "estado",
                                String.valueOf(retiro.getEstado()), "solicitud", retiro.getFechaHoraSolicitud(),
                                "salida", retiro.getFechaHoraSalida()));
                    }
                    return AsistenteApoyo.mapa("retiros", filas);
                });
    }

    private HerramientaAsistente nube() {
        return AsistenteApoyo.lectura("nube_nexa",
                "Archivos y carpetas que esta persona ve en Nube Nexa: solo el nombre, el tipo y la fecha. "
                        + "No devuelve el archivo.",
                Map.of("carpeta_id", AsistenteApoyo.prop("integer", "Carpeta. Sin indicarla, la raíz.")),
                List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    boolean esAdmin = ctx.roles().contains("ROLE_ADMIN");
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (NubeNodo nodo : nubeNodoService.listarVisibles(ctx.usuarioId(), esAdmin,
                            AsistenteApoyo.numero(entrada.get("carpeta_id")))) {
                        if (filas.size() >= MAX_FILAS) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa("id", nodo.getId(), "nombre", nodo.getNombre(), "tipo",
                                nodo.getTipo() == null ? "" : nodo.getTipo().name(), "fecha", nodo.getFechaCreacion()));
                    }
                    return AsistenteApoyo.mapa("nodos", filas);
                });
    }
}
