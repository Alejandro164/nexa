package com.chavescr.nexa.service;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

import com.chavescr.nexa.entity.Direccion;

/**
 * Almacén de objetos privado, reutilizable por cualquier módulo.
 * Toda clave se rechaza si está vacía, contiene {@code ..} o no empieza por el prefijo de la dirección.
 * Si el almacén no está configurado, las operaciones lanzan {@link IllegalStateException}
 * y el resto de la aplicación sigue arrancando.
 */
public interface AlmacenObjetos {

    static String prefijoDireccion(Direccion direccion) {
        String cedula = direccion.getInstitucion() != null ? direccion.getInstitucion().getCedula() : null;
        String digitos = cedula == null ? "" : cedula.replaceAll("\\D", "");
        return (digitos.isBlank() ? "" : digitos + "/") + "dir-" + direccion.getId();
    }

    boolean configurado();

    /**
     * Firma una subida {@code PUT} de diez minutos para una sola clave.
     * Un tipo vacío se firma como {@code application/octet-stream}.
     */
    String firmarSubida(String clave, String contentType, String prefijo);

    /**
     * Firma una lectura {@code GET} de diez minutos.
     * {@code disposicion} es el valor de {@code Content-Disposition} (inline o attachment).
     */
    String firmarLectura(String clave, String disposicion, String prefijo);

    /**
     * Igual que {@link #firmarLectura(String, String, String)} con otra vigencia.
     * La vigencia tiene que estar entre un minuto y 24 horas.
     */
    String firmarLectura(String clave, String disposicion, String prefijo, Duration duracion);

    OptionalLong tamano(String clave, String prefijo);

    boolean existe(String clave, String prefijo);

    Optional<InputStream> abrir(String clave, String prefijo);

    void descargar(String clave, Path destino, String prefijo);

    void subir(String clave, Path origen, String contentType, String prefijo);

    void borrar(String clave, String prefijo);
}
