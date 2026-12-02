package com.chavescr.nexa.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.AsistenteConfiguracion;
import com.chavescr.nexa.repository.AsistenteConfiguracionRepository;

/** Conexión del Chat Asistente con DeepSeek: una sola para el sistema, administrada por System Config. */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class AsistenteConfiguracionService {

    private final AsistenteConfiguracionRepository repository;
    private final CifradoService cifradoService;
    private final String modeloClasificador;
    private final String modeloRespuesta;
    private final Map<String, String> modelos;

    public AsistenteConfiguracionService(AsistenteConfiguracionRepository repository, CifradoService cifradoService,
            @Value("${nexa.asistente.modelo-clasificador}") String modeloClasificador,
            @Value("${nexa.asistente.modelo-respuesta}") String modeloRespuesta,
            @Value("${nexa.asistente.modelo-respuesta-etiqueta}") String etiquetaRespuesta,
            @Value("${nexa.asistente.modelo-alternativa:}") String modeloAlternativa,
            @Value("${nexa.asistente.modelo-alternativa-etiqueta:}") String etiquetaAlternativa) {
        this.repository = repository;
        this.cifradoService = cifradoService;
        this.modeloClasificador = exigir(modeloClasificador, "nexa.asistente.modelo-clasificador");
        this.modeloRespuesta = exigir(modeloRespuesta, "nexa.asistente.modelo-respuesta");
        Map<String, String> permitidos = new LinkedHashMap<>();
        permitidos.put(this.modeloRespuesta, etiqueta(etiquetaRespuesta, this.modeloRespuesta));
        if (modeloAlternativa != null && !modeloAlternativa.isBlank()
                && !modeloAlternativa.equals(this.modeloRespuesta)) {
            permitidos.put(modeloAlternativa.trim(), etiqueta(etiquetaAlternativa, modeloAlternativa.trim()));
        }
        this.modelos = Map.copyOf(permitidos);
    }

    /** Nombre que usa el clasificador, leído del perfil activo. */
    public String modeloClasificador() {
        return modeloClasificador;
    }

    /** Modelos que se pueden elegir, en el orden del perfil, con el texto de la pantalla. */
    public Map<String, String> modelos() {
        return modelos;
    }

    public boolean modeloPermitido(String modelo) {
        return modelo != null && modelos.containsKey(modelo);
    }

    public AsistenteConfiguracion obtener() {
        return repository.findFirstByOrderByIdAsc().orElseGet(AsistenteConfiguracion::new);
    }

    /** Si el botón del chat se muestra a los usuarios. */
    public boolean estaDisponible() {
        return repository.findFirstByOrderByIdAsc()
                .map(config -> config.isDisponible() && modeloPermitido(config.getModelo()))
                .orElse(false);
    }

    /** Por qué el chat no se muestra, o null si está disponible. */
    public String motivoNoDisponible() {
        AsistenteConfiguracion config = obtener();
        if (!config.tieneApiKey()) {
            return "El asistente todavía no tiene una API key.";
        }
        if (!modeloPermitido(config.getModelo())) {
            return "El asistente no está disponible porque el modelo configurado no está en la lista del ambiente.";
        }
        if (!Boolean.TRUE.equals(config.getActivo())) {
            return "El asistente está desactivado.";
        }
        return null;
    }

    /** La llave descifrada; solo para llamar a la API. */
    public String apiKey() {
        AsistenteConfiguracion config = obtener();
        if (!config.tieneApiKey()) {
            throw new IllegalArgumentException("El asistente todavía no tiene una API key configurada.");
        }
        if (!modeloPermitido(config.getModelo())) {
            throw new IllegalArgumentException("El modelo guardado no está en la lista del ambiente. Elige uno en Configuración.");
        }
        return cifradoService.descifrar(config.getApiKeyCifrada());
    }

    /**
     * @param nuevaApiKey en blanco mantiene la llave guardada.
     */
    @Transactional(rollbackFor = Exception.class)
    public AsistenteConfiguracion guardar(String nuevaApiKey, String modelo, boolean activo) {
        if (!modeloPermitido(modelo)) {
            throw new IllegalArgumentException("Elige uno de los modelos disponibles.");
        }
        AsistenteConfiguracion config = obtener();
        boolean pegaNueva = nuevaApiKey != null && !nuevaApiKey.isBlank();
        if (pegaNueva) {
            String llave = nuevaApiKey.trim();
            if (llave.startsWith("xai-")) {
                throw new IllegalArgumentException(
                        "Esa llave es del proveedor anterior. Pega una API key de DeepSeek.");
            }
            config.setApiKeyCifrada(cifradoService.cifrar(llave));
            config.setUltimaPruebaExitosa(null);
        } else if (config.tieneApiKey() && llaveGuardadaEsDelProveedorAnterior(config)) {
            throw new IllegalArgumentException(
                    "La llave guardada es del proveedor anterior. Pega una API key de DeepSeek.");
        }
        if (activo && !config.tieneApiKey()) {
            throw new IllegalArgumentException("Ingresa la API key antes de activar el asistente.");
        }
        config.setModelo(modelo);
        config.setActivo(activo);
        config.setFechaActualizacion(LocalDateTime.now());
        return repository.save(config);
    }

    private static String exigir(String valor, String propiedad) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("Falta la propiedad " + propiedad + ".");
        }
        return valor.trim();
    }

    private static String etiqueta(String etiqueta, String nombre) {
        return etiqueta == null || etiqueta.isBlank() ? nombre : etiqueta.trim();
    }

    private boolean llaveGuardadaEsDelProveedorAnterior(AsistenteConfiguracion config) {
        String actual = cifradoService.descifrar(config.getApiKeyCifrada());
        return actual != null && actual.startsWith("xai-");
    }

    @Transactional(rollbackFor = Exception.class)
    public void registrarPruebaExitosa() {
        repository.findFirstByOrderByIdAsc().ifPresent(config -> {
            config.setUltimaPruebaExitosa(LocalDateTime.now());
            repository.save(config);
        });
    }
}
