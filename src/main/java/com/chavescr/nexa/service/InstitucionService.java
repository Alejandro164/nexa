package com.chavescr.nexa.service;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.DireccionRegional;
import com.chavescr.nexa.entity.Institucion;
import com.chavescr.nexa.entity.OfertaEducativa;
import com.chavescr.nexa.repository.InstitucionRepository;
import com.chavescr.nexa.repository.DireccionRepository;
import com.chavescr.nexa.repository.NivelAcademicoRepository;
import com.chavescr.nexa.repository.UsuarioRepository;

@Service
@Transactional
public class InstitucionService {

    private final InstitucionRepository institucionRepository;
    private final DireccionRepository direccionRepository;
    private final UsuarioRepository usuarioRepository;
    private final NivelAcademicoRepository nivelAcademicoRepository;

    public InstitucionService(InstitucionRepository institucionRepository, DireccionRepository direccionRepository,
            UsuarioRepository usuarioRepository, NivelAcademicoRepository nivelAcademicoRepository) {
        this.institucionRepository = institucionRepository;
        this.direccionRepository = direccionRepository;
        this.usuarioRepository = usuarioRepository;
        this.nivelAcademicoRepository = nivelAcademicoRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<Institucion> listar() {
        if (direccionRepository.existsByInstitucionIsNull()) {
            asegurarInstituciones();
        }
        List<Institucion> instituciones = institucionRepository.findAllConDirecciones();
        for (Institucion institucion : instituciones) {
            asegurarEntrada(institucion);
        }
        return instituciones;
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public Institucion obtener(Long id) {
        return institucionRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Institución no encontrada"));
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<Direccion> ofertas(Long institucionId) {
        return direccionRepository.findByInstitucionId(institucionId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void asegurarInstituciones() {
        for (Direccion direccion : direccionRepository.findByInstitucionIsNull()) {
            Institucion institucion = new Institucion();
            institucion.setNombre(direccion.getNombre());
            institucion.setRazonSocial(direccion.getRazonSocial());
            institucion.setCedula(cedulaLibre(texto(direccion.getCedula())));
            institucion.setDireccionRegional(direccion.getDireccionRegional());
            institucion.setCircuito(direccion.getCircuito());
            institucion.setProvincia(direccion.getProvincia());
            institucion.setCanton(direccion.getCanton());
            institucion.setDistrito(direccion.getDistrito());
            institucion.setDireccion(direccion.getDireccion());
            institucion.setTelefono(direccion.getTelefono());
            institucion.setEmail(direccion.getEmail());
            institucion.setActiva(direccion.getActiva() == null || direccion.getActiva());
            institucionRepository.save(institucion);
            direccion.setInstitucion(institucion);
            direccionRepository.save(direccion);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Institucion guardar(Long institucionId, String cedula, String nombre, String direccion, String telefono,
            String email, boolean activa, List<String> ofertas, Map<String, String> codigos, String principal) {
        return guardar(institucionId, cedula, nombre, null, direccion, telefono, email, activa, ofertas, codigos,
                principal, null, null, null, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Institucion guardar(Long institucionId, String cedula, String nombre, String razonSocial, String direccion,
            String telefono, String email, boolean activa, List<String> ofertas, Map<String, String> codigos,
            String principal, String direccionRegional, String circuito, String provincia, String canton,
            String distrito) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre de la institución es obligatorio.");
        }
        LinkedHashSet<OfertaEducativa> elegidas = ofertasSeleccionadas(ofertas);
        if (elegidas.isEmpty()) {
            throw new IllegalArgumentException("Seleccione al menos una dirección: Preescolar, Primaria o Secundaria.");
        }
        OfertaEducativa entrada = resolverEntrada(elegidas, principal);
        DireccionRegional regional = DireccionRegional.desdeNombre(direccionRegional);
        String circuitoValidado = validarCircuito(circuito);
        UbicacionNormalizada ubicacion = validarUbicacion(provincia, canton, distrito);

        Institucion institucion = institucionId == null ? new Institucion() : obtener(institucionId);
        String cedulaNormalizada = texto(cedula);
        if (cedulaNormalizada != null) {
            institucionRepository.findByCedula(cedulaNormalizada)
                    .filter(existente -> institucion.getId() == null || !existente.getId().equals(institucion.getId()))
                    .ifPresent(existente -> {
                        throw new IllegalArgumentException("Ya existe una institución con esa cédula.");
                    });
        }
        institucion.setCedula(cedulaNormalizada);
        institucion.setNombre(nombre.trim());
        institucion.setRazonSocial(texto(razonSocial));
        institucion.setDireccionRegional(regional);
        institucion.setCircuito(circuitoValidado);
        institucion.setProvincia(ubicacion.provincia());
        institucion.setCanton(ubicacion.canton());
        institucion.setDistrito(ubicacion.distrito());
        institucion.setDireccion(texto(direccion));
        institucion.setTelefono(texto(telefono));
        institucion.setEmail(texto(email));
        institucion.setActiva(activa);
        institucionRepository.save(institucion);

        List<Direccion> actuales = direccionRepository.findByInstitucionId(institucion.getId());
        Direccion sinClasificar = actuales.stream().filter(inst -> inst.getOferta() == null).findFirst().orElse(null);
        Set<Long> conservadas = new HashSet<>();

        for (OfertaEducativa oferta : OfertaEducativa.values()) {
            if (!elegidas.contains(oferta)) {
                continue;
            }
            String codigo = texto(codigos.get(oferta.name()));
            if (codigo == null) {
                throw new IllegalArgumentException("El código presupuestario de " + oferta.getEtiqueta() + " es obligatorio.");
            }
            Direccion registro = actuales.stream()
                    .filter(inst -> oferta == inst.getOferta())
                    .findFirst()
                    .orElse(null);
            if (registro == null) {
                registro = sinClasificar;
                sinClasificar = null;
            }
            if (registro == null) {
                registro = new Direccion(institucion.getNombre(), codigo);
            }
            validarCodigoLibre(codigo, registro.getId());
            copiarInstitucion(registro, institucion, oferta, codigo);
            registro.setPrincipal(oferta == entrada);
            direccionRepository.save(registro);
            conservadas.add(registro.getId());
        }

        for (Direccion registro : actuales) {
            if (conservadas.contains(registro.getId())) {
                continue;
            }
            if (tieneDatos(registro.getId())) {
                String cual = registro.getOferta() == null ? "la dirección actual" : registro.getOferta().getEtiqueta();
                throw new IllegalArgumentException("No se puede quitar " + cual + " porque ya tiene personas o secciones.");
            }
            direccionRepository.delete(registro);
        }
        return institucion;
    }

    @Transactional(rollbackFor = Exception.class)
    public void eliminar(Long institucionId) {
        Institucion institucion = obtener(institucionId);
        for (Direccion direccion : direccionRepository.findByInstitucionId(institucionId)) {
            if (tieneDatos(direccion.getId())) {
                throw new IllegalArgumentException("No se puede eliminar la institución porque " + direccion.getPresentacion()
                        + " ya tiene personas o secciones.");
            }
            direccionRepository.delete(direccion);
        }
        institucionRepository.delete(institucion);
    }

    private void asegurarEntrada(Institucion institucion) {
        if (institucion.getDirecciones() == null || institucion.getDirecciones().isEmpty()) {
            return;
        }
        if (institucion.getDirecciones().stream().anyMatch(Direccion::isPrincipal)) {
            return;
        }
        Direccion elegida = Direccion.entrada(institucion.getDirecciones());
        elegida.setPrincipal(true);
        direccionRepository.save(elegida);
    }

    private static OfertaEducativa resolverEntrada(LinkedHashSet<OfertaEducativa> elegidas, String principal) {
        if (principal != null && !principal.isBlank()) {
            OfertaEducativa oferta;
            try {
                oferta = OfertaEducativa.valueOf(principal.trim());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("La dirección de entrada no es válida.");
            }
            if (!elegidas.contains(oferta)) {
                throw new IllegalArgumentException(
                        "La dirección de entrada tiene que ser una de las direcciones marcadas.");
            }
            return oferta;
        }
        for (OfertaEducativa oferta : OfertaEducativa.values()) {
            if (elegidas.contains(oferta)) {
                return oferta;
            }
        }
        throw new IllegalArgumentException("Seleccione al menos una dirección: Preescolar, Primaria o Secundaria.");
    }

    private void copiarInstitucion(Direccion direccion, Institucion institucion, OfertaEducativa oferta, String codigo) {
        direccion.setInstitucion(institucion);
        direccion.setOferta(oferta);
        direccion.setNombre(institucion.getNombre());
        direccion.setRazonSocial(institucion.getRazonSocial());
        direccion.setCodigo(codigo);
        direccion.setDireccionRegional(institucion.getDireccionRegional());
        direccion.setCircuito(institucion.getCircuito());
        direccion.setProvincia(institucion.getProvincia());
        direccion.setCanton(institucion.getCanton());
        direccion.setDistrito(institucion.getDistrito());
        direccion.setDireccion(institucion.getDireccion());
        direccion.setTelefono(institucion.getTelefono());
        direccion.setEmail(institucion.getEmail());
        direccion.setActiva(institucion.getActiva());
    }

    private boolean tieneDatos(Long direccionId) {
        return usuarioRepository.countByDireccionId(direccionId) > 0
                || nivelAcademicoRepository.existsByDireccionId(direccionId);
    }

    private void validarCodigoLibre(String codigo, Long direccionId) {
        direccionRepository.findByCodigo(codigo)
                .filter(existente -> direccionId == null || !existente.getId().equals(direccionId))
                .ifPresent(existente -> {
                    throw new IllegalArgumentException("El código " + codigo + " ya está en uso.");
                });
    }

    private String cedulaLibre(String cedula) {
        if (cedula == null || institucionRepository.findByCedula(cedula).isPresent()) {
            return null;
        }
        return cedula;
    }

    private static LinkedHashSet<OfertaEducativa> ofertasSeleccionadas(List<String> ofertas) {
        LinkedHashSet<OfertaEducativa> elegidas = new LinkedHashSet<>();
        if (ofertas == null) {
            return elegidas;
        }
        for (String valor : ofertas) {
            if (valor != null && !valor.isBlank()) {
                elegidas.add(OfertaEducativa.valueOf(valor.trim()));
            }
        }
        return elegidas;
    }

    private static String validarCircuito(String valor) {
        String limpio = texto(valor);
        if (limpio == null) {
            return null;
        }
        if (!limpio.matches("^\\d{2}$")) {
            throw new IllegalArgumentException("El circuito debe tener exactamente 2 dígitos numéricos (ej. 01).");
        }
        return limpio;
    }

    private static UbicacionNormalizada validarUbicacion(String provincia, String canton, String distrito) {
        String p = texto(provincia);
        String c = texto(canton);
        String d = texto(distrito);
        if (c != null && p == null) {
            throw new IllegalArgumentException("Seleccione una provincia antes de indicar el cantón.");
        }
        if (d != null && c == null) {
            throw new IllegalArgumentException("Seleccione un cantón antes de indicar el distrito.");
        }
        if (p == null) {
            return new UbicacionNormalizada(null, null, null);
        }
        UbicacionesCostaRica catalogo = CatalogoUbicaciones.INSTANCIA;
        if (catalogo == null) {
            return new UbicacionNormalizada(p, c, d);
        }
        String pCanonica = catalogo.provincia(p);
        if (pCanonica == null) {
            throw new IllegalArgumentException("La provincia seleccionada no es válida.");
        }
        String cCanonico = null;
        if (c != null) {
            cCanonico = catalogo.canton(pCanonica, c);
            if (cCanonico == null) {
                throw new IllegalArgumentException("El cantón seleccionado no pertenece a la provincia elegida.");
            }
        }
        String dCanonico = null;
        if (d != null) {
            dCanonico = catalogo.distrito(pCanonica, cCanonico, d);
            if (dCanonico == null) {
                throw new IllegalArgumentException("El distrito seleccionado no pertenece al cantón elegido.");
            }
        }
        return new UbicacionNormalizada(pCanonica, cCanonico, dCanonico);
    }

    private static final class CatalogoUbicaciones {
        private static final UbicacionesCostaRica INSTANCIA = cargar();

        private static UbicacionesCostaRica cargar() {
            try {
                return UbicacionesCostaRica.cargar();
            } catch (IOException e) {
                return null;
            }
        }
    }

    private record UbicacionNormalizada(String provincia, String canton, String distrito) {
    }

    private static String texto(String valor) {
        if (valor == null) {
            return null;
        }
        String recortado = valor.trim();
        return recortado.isEmpty() ? null : recortado;
    }
}
