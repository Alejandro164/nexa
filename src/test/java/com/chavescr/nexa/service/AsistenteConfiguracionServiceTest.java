package com.chavescr.nexa.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.chavescr.nexa.entity.AsistenteConfiguracion;
import com.chavescr.nexa.repository.AsistenteConfiguracionRepository;

@ExtendWith(MockitoExtension.class)
class AsistenteConfiguracionServiceTest {

    @Mock
    private AsistenteConfiguracionRepository repository;
    @Mock
    private CifradoService cifradoService;

    private AsistenteConfiguracionService service;

    @BeforeEach
    void preparar() {
        service = new AsistenteConfiguracionService(repository, cifradoService,
                "deepseek-flash", "deepseek-flash", "DeepSeek Flash - recomendado",
                "deepseek-v4-pro", "DeepSeek V4 Pro");
    }

    @Test
    void unaLlaveXaiNoSeGuarda() {
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(new AsistenteConfiguracion()));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.guardar("xai-abc", "deepseek-flash", false));

        assertTrue(error.getMessage().contains("proveedor anterior"));
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void noSePuedeSeguirConLaLlaveAnterior() {
        AsistenteConfiguracion config = new AsistenteConfiguracion();
        config.setApiKeyCifrada("cifrada");
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(config));
        when(cifradoService.descifrar("cifrada")).thenReturn("xai-vieja");

        assertThrows(IllegalArgumentException.class, () -> service.guardar("  ", "deepseek-flash", true));
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void unModeloGrokDejaElAsistenteNoDisponible() {
        AsistenteConfiguracion config = new AsistenteConfiguracion();
        config.setModelo("grok-4.7");
        config.setActivo(true);
        config.setApiKeyCifrada("cifrada");
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(config));

        assertTrue(config.isDisponible());
        assertFalse(service.modeloPermitido(config.getModelo()));
        assertFalse(service.estaDisponible());
    }
}
