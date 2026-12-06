package com.chavescr.nexa.dto;

/**
 * URL firmada para que el navegador suba un archivo directo al almacén R2.
 * {@code contentType} es el tipo incluido en la firma; el {@code PUT} debe repetirlo.
 */
public record UrlSubidaNube(String url, String clave, String contentType) {
}
