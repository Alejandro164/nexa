package com.chavescr.nexa.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.AsistenteConfiguracion;
import com.chavescr.nexa.repository.AsistenteConfiguracionRepository;

/** Conexión del Chat Asistente con DeepSeek: una sola para el sistema, administrada por System Config. */
@Service
@Transactional(readOnly = true, rollbackFor = Exception.class)
public class AsistenteConfiguracionService {

    /** Modelos que se pueden elegir, con su descripción para la pantalla de configuración. */
    public static final Map<String, String> MODELOS = modelos();

    private final AsistenteConfiguracionRepository repository;
    private final CifradoService cifradoService;

    public AsistenteConfiguracionService(AsistenteConfiguracionRepository repository, CifradoService cifradoService) {
        this.repository = repository;
        this.cifradoService = cifradoService;
    }

    private static Map<String, String> modelos() {
        Map<String, String> modelos = new LinkedHashMap<>();
        modelos.put("deepseek-flash", "DeepSeek Flash — recomendado");
        modelos.put("deepseek-v4-pro", "DeepSeek V4 Pro");
        return modelos;
    }

    public AsistenteConfiguracion obtener() {
        return repository.findFirstByOrderByIdAsc().orElseGet(AsistenteConfiguracion::new);
    }

    /** Si el botón del chat se muestra a los usuarios. */
    public boolean estaDisponible() {
        return repository.findFirstByOrderByIdAsc().map(AsistenteConfiguracion::isDisponible).orElse(false);
    }

    /** Por qué el chat no se muestra, o null si está disponible. */
    public String motivoNoDisponible() {
        AsistenteConfiguracion config = obtener();
        if (!config.tieneApiKey()) {
            return "El asistente todavía no tiene una API key.";
        }
        if (!config.modeloPermitido()) {
            return "El asistente no está disponible porque el modelo configurado no es de DeepSeek.";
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
        if (!config.modeloPermitido()) {
            throw new IllegalArgumentException("El modelo guardado no es de DeepSeek. Elige uno en Configuración.");
        }
        return cifradoService.descifrar(config.getApiKeyCifrada());
    }

    /**
     * @param nuevaApiKey en blanco mantiene la llave guardada.
     */
    @Transactional(rollbackFor = Exception.class)
    public AsistenteConfiguracion guardar(String nuevaApiKey, String modelo, boolean activo) {
        if (modelo == null || !MODELOS.containsKey(modelo)) {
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
