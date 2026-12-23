package com.chavescr.nexa.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.dto.EstudianteFamiliar;
import com.chavescr.nexa.entity.NivelAcademico;
import com.chavescr.nexa.repository.DirectorioContactoRepository;
import com.chavescr.nexa.repository.FamiliaresRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;

@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class DirectorioContactoService {
    private static final List<String> PERSONAL = List.of("ROLE_ADMIN", "ROLE_DIRECTOR", "ROLE_DOCENTE");
    private final DirectorioContactoRepository contactos;
    private final FamiliaresRepository familiares;
    private final NivelAcademicoRepository niveles;

    public DirectorioContactoService(DirectorioContactoRepository contactos, FamiliaresRepository familiares,
            NivelAcademicoRepository niveles) {
        this.contactos = contactos;
        this.familiares = familiares;
        this.niveles = niveles;
    }

    public record Filtros(String q, String campo, Integer grado, String seccion, String rol, String medio,
            Integer pagina, Integer tamano) {
        public Filtros {
            q = q == null ? "" : q.strip();
            campo = campo == null ? "todas" : campo;
            seccion = seccion == null ? "" : seccion;
            rol = rol == null ? "" : rol;
            medio = medio == null ? "" : medio;
            pagina = pagina == null ? 1 : Math.max(1, pagina);
            tamano = tamano != null && (tamano == 25 || tamano == 50) ? tamano : 10;
        }

        public boolean activos() {
            return !q.isEmpty() || grado != null || !seccion.isEmpty() || !rol.isEmpty() || !medio.isEmpty();
        }
    }

    public record Directorio(List<?> filas, long total, int pagina, int tamano,
            Map<Long, List<String>> estudiantesPorPadre) {
        public String colorAvatar(long id) {
            return FormatoVista.colorAvatar(id);
        }

        public int paginas() {
            return (int) Math.ceil((double) total / tamano);
        }

        public List<Integer> numeros() {
            int ultima = paginas();
            List<Integer> numeros = new ArrayList<>();
            for (int i = 1; i <= ultima; i++) {
                if (ultima <= 7 || i == 1 || i == ultima || Math.abs(i - pagina) <= 1) {
                    if (i > 1 && numeros.get(numeros.size() - 1) != i - 1) numeros.add(-1);
                    numeros.add(i);
                }
            }
            return numeros;
        }
    }

    public List<NivelAcademico> grupos(Long direccionId) {
        return niveles.findByDireccionIdAndActivoTrueOrderByGradoAscSeccionAsc(direccionId);
    }

    private String normalizar(String valor) {
        return FormatoVista.normalizar(valor).replace(" ", "").replace("-", "");
    }

    public Directorio listarGrupos(List<NivelAcademico> nivelesActivos, Filtros f) {
        String q = normalizar(f.q());
        var grupos = nivelesActivos.stream()
                .filter(n -> f.grado() == null || f.grado().equals(n.getGrado()))
                .filter(n -> f.seccion().isEmpty() || f.seccion().equals(n.getSeccion()))
                .filter(n -> normalizar(n.getNombreCompleto()).contains(q))
                .toList();
        int pagina = Math.min(f.pagina(), Math.max(1, (grupos.size() + f.tamano() - 1) / f.tamano()));
        int inicio = (pagina - 1) * f.tamano();
        return new Directorio(grupos.subList(inicio, Math.min(inicio + f.tamano(), grupos.size())),
                grupos.size(), pagina, f.tamano(), Map.of());
    }

    public Directorio listarPersonas(Long direccionId, String tipo, Filtros f) {
        String q = normalizar(f.q());
        List<String> roles = switch (tipo) {
            case "estudiantes" -> List.of("ROLE_ESTUDIANTE");
            case "padres" -> List.of("ROLE_PADRE");
            case "personal" -> PERSONAL.contains(f.rol()) ? List.of(f.rol()) : PERSONAL;
            default -> throw new IllegalArgumentException("Directorio desconocido.");
        };
        Page<Long> ids = buscar(direccionId, tipo, roles, f, q, f.pagina());
        if (ids.isEmpty() && ids.getTotalPages() > 0) {
            ids = buscar(direccionId, tipo, roles, f, q, ids.getTotalPages());
        }
        if (ids.isEmpty()) return new Directorio(List.of(), 0, 1, f.tamano(), Map.of());
        Map<Long, List<String>> hijos = "padres".equals(tipo)
                ? familiares.estudiantesDe(direccionId, ids.getContent()).stream()
                        .collect(Collectors.groupingBy(EstudianteFamiliar::encargadoId,
                                Collectors.mapping(EstudianteFamiliar::nombre, Collectors.toList())))
                : Map.of();
        return new Directorio(contactos.cargar(direccionId, ids.getContent()), ids.getTotalElements(),
                ids.getNumber() + 1, f.tamano(), hijos);
    }

    private Page<Long> buscar(Long direccionId, String tipo, List<String> roles, Filtros f, String q, int pagina) {
        return contactos.buscar(direccionId, tipo, roles, f.campo(), q, f.medio(), f.grado(), f.seccion(),
                PageRequest.of(pagina - 1, f.tamano()));
    }
}
