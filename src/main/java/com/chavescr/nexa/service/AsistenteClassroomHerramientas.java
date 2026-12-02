package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.chavescr.nexa.dto.ContextoAsistente;
import com.chavescr.nexa.dto.ContextoClase;
import com.chavescr.nexa.entity.ClassroomPublicacion;
import com.chavescr.nexa.service.ClassroomService.ClaseVisible;

/** Classroom en solo lectura: no llama a listarClases, que crea filas. */
@Service
public class AsistenteClassroomHerramientas implements ProveedorHerramientasAsistente {

    private static final int MAX_PUBLICACIONES = 40;

    private final ClassroomService classroomService;

    public AsistenteClassroomHerramientas(ClassroomService classroomService) {
        this.classroomService = classroomService;
    }

    @Override
    public List<HerramientaAsistente> herramientas() {
        return List.of(clases(), publicaciones());
    }

    private HerramientaAsistente clases() {
        return AsistenteApoyo.lectura("clases_de_classroom",
                "Clases de Classroom que esta persona ya puede abrir: materia, sección, docentes y, si la clase "
                        + "ya existe, su id. No crea clases nuevas.",
                Map.of(), List.of(),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (ClaseVisible clase : classroomService.listarClasesLectura(ctx.direccionId(), ctx.usuarioId(),
                            ctx.roles())) {
                        filas.add(AsistenteApoyo.mapa("id", clase.id(), "materia", clase.materia(), "seccion",
                                clase.seccion(), "docentes", clase.docentes(), "rol", clase.rol(), "estudiantes",
                                clase.estudiantes(), "por_revisar", clase.porRevisar()));
                    }
                    return AsistenteApoyo.mapa("clases", filas);
                });
    }

    private HerramientaAsistente publicaciones() {
        return AsistenteApoyo.lectura("publicaciones_de_clase",
                "Tablón de una clase: tipo, título, tema, fecha de entrega y texto. No devuelve archivos. "
                        + "El id sale de clases_de_classroom.",
                Map.of("clase_id", AsistenteApoyo.prop("integer", "Id de la clase.")),
                List.of("clase_id"),
                ContextoAsistente::veEscolar,
                (entrada, ctx) -> {
                    Long claseId = AsistenteApoyo.numero(entrada.get("clase_id"));
                    if (claseId == null) {
                        throw new ErrorHerramienta("Falta el clase_id. Búscalo con clases_de_classroom.");
                    }
                    ContextoClase contexto = classroomService.contexto(ctx.direccionId(), claseId, ctx.usuarioId(),
                            ctx.roles());
                    List<Map<String, Object>> filas = new ArrayList<>();
                    for (ClassroomPublicacion publicacion : classroomService.tablon(contexto)) {
                        if (filas.size() >= MAX_PUBLICACIONES) {
                            break;
                        }
                        filas.add(AsistenteApoyo.mapa(
                                "id", publicacion.getId(),
                                "tipo", String.valueOf(publicacion.getTipo()),
                                "titulo", publicacion.getTitulo(),
                                "tema", publicacion.getTema(),
                                "entrega", publicacion.getFechaEntrega(),
                                "texto", publicacion.getContenido()));
                    }
                    return AsistenteApoyo.mapa("publicaciones", filas);
                });
    }
}
