package com.chavescr.nexa.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/**
 * Cloudflare R2 con la API de S3. El bucket sigue privado: el navegador solo usa URLs firmadas.
 * Los checksums van en {@code WHEN_REQUIRED} porque R2 rechaza {@code x-amz-checksum-mode}.
 */
@Service
public class R2StorageService implements AlmacenObjetos {

    private static final Logger log = LoggerFactory.getLogger(R2StorageService.class);
    private static final Duration DURACION = Duration.ofMinutes(10);
    private static final Duration VIGENCIA_MINIMA = Duration.ofMinutes(1);
    private static final Duration VIGENCIA_MAXIMA = Duration.ofHours(24);
    private static final String TIPO_BINARIO = "application/octet-stream";
    private static final String SIN_CONFIGURACION = "El almacenamiento de la nube (Cloudflare R2) no está configurado.";

    private final S3Client cliente;
    private final S3Presigner presigner;
    private final String bucket;
    private final boolean configurado;

    public R2StorageService(
            @Value("${r2.endpoint:}") String endpoint,
            @Value("${r2.bucket:}") String bucket,
            @Value("${r2.access-key-id:}") String accessKeyId,
            @Value("${r2.secret-access-key:}") String secretAccessKey,
            @Value("${r2.region:auto}") String region) {
        S3Client creado = null;
        S3Presigner firmador = null;
        String nombreBucket = "";
        boolean listo = false;
        if (enBlanco(endpoint) || enBlanco(bucket) || enBlanco(accessKeyId) || enBlanco(secretAccessKey)) {
            log.info("R2 sin credenciales. Nube Nexa no firmará URLs hasta que se configuren R2_ENDPOINT, R2_BUCKET, R2_ACCESS_KEY_ID y R2_SECRET_ACCESS_KEY.");
        } else {
            try {
                String zona = enBlanco(region) ? "auto" : region.trim();
                StaticCredentialsProvider credenciales = StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKeyId, secretAccessKey));
                S3Configuration s3 = S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build();
                URI destino = URI.create(endpoint.trim());
                creado = S3Client.builder()
                        .endpointOverride(destino)
                        .region(Region.of(zona))
                        .credentialsProvider(credenciales)
                        .serviceConfiguration(s3)
                        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                        .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                        .build();
                firmador = S3Presigner.builder()
                        .endpointOverride(destino)
                        .region(Region.of(zona))
                        .credentialsProvider(credenciales)
                        .serviceConfiguration(s3)
                        .build();
                nombreBucket = bucket.trim();
                listo = true;
            } catch (RuntimeException e) {
                if (creado != null) {
                    creado.close();
                }
                if (firmador != null) {
                    firmador.close();
                }
                creado = null;
                firmador = null;
                log.warn("No se pudo iniciar el almacenamiento de la nube (R2).", e);
            }
        }
        this.cliente = creado;
        this.presigner = firmador;
        this.bucket = nombreBucket;
        this.configurado = listo;
    }

    @Override
    public boolean configurado() {
        return configurado;
    }

    @Override
    public String firmarSubida(String clave, String contentType, String prefijo) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        String tipo = enBlanco(contentType) ? TIPO_BINARIO : contentType;
        PutObjectRequest put = PutObjectRequest.builder()
                .bucket(bucket)
                .key(clave)
                .contentType(tipo)
                .build();
        try {
            return presigner.presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(DURACION)
                    .putObjectRequest(put)
                    .build()).url().toExternalForm();
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo preparar la subida.");
        }
    }

    @Override
    public String firmarLectura(String clave, String disposicion, String prefijo) {
        return firmarLectura(clave, disposicion, prefijo, DURACION);
    }

    @Override
    public String firmarLectura(String clave, String disposicion, String prefijo, Duration duracion) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        if (duracion == null || duracion.compareTo(VIGENCIA_MINIMA) < 0 || duracion.compareTo(VIGENCIA_MAXIMA) > 0) {
            throw new IllegalArgumentException("La vigencia del enlace no es válida.");
        }
        GetObjectRequest.Builder get = GetObjectRequest.builder()
                .bucket(bucket)
                .key(clave);
        if (!enBlanco(disposicion)) {
            get.responseContentDisposition(disposicion);
        }
        try {
            return presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(duracion)
                    .getObjectRequest(get.build())
                    .build()).url().toExternalForm();
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo preparar la descarga.");
        }
    }

    @Override
    public OptionalLong tamano(String clave, String prefijo) {
        Optional<HeadObjectResponse> respuesta = consultar(clave, prefijo);
        if (respuesta.isEmpty() || respuesta.get().contentLength() == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(respuesta.get().contentLength());
    }

    @Override
    public boolean existe(String clave, String prefijo) {
        return consultar(clave, prefijo).isPresent();
    }

    @Override
    public Optional<InputStream> abrir(String clave, String prefijo) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        try {
            return Optional.of(cliente.getObject(GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(clave)
                    .build()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            registrarFallo(clave, e.statusCode());
            throw new IllegalStateException("No se pudo leer el archivo.");
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo leer el archivo.");
        }
    }

    @Override
    public void descargar(String clave, Path destino, String prefijo) {
        Optional<InputStream> abierto = abrir(clave, prefijo);
        if (abierto.isEmpty()) {
            throw new IllegalStateException("No se pudo leer el archivo.");
        }
        try (InputStream in = abierto.get()) {
            Files.copy(in, destino, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el archivo.");
        }
    }

    @Override
    public void subir(String clave, Path origen, String contentType, String prefijo) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        String tipo = enBlanco(contentType) ? TIPO_BINARIO : contentType;
        try {
            cliente.putObject(PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(clave)
                    .contentType(tipo)
                    .build(), RequestBody.fromFile(origen));
        } catch (S3Exception e) {
            registrarFallo(clave, e.statusCode());
            throw new IllegalStateException("No se pudo guardar el archivo.");
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo guardar el archivo.");
        }
    }

    @Override
    public void borrar(String clave, String prefijo) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        try {
            cliente.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(clave)
                    .build());
        } catch (NoSuchKeyException e) {
            return;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return;
            }
            registrarFallo(clave, e.statusCode());
            throw new IllegalStateException("No se pudo eliminar el archivo.");
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo eliminar el archivo.");
        }
    }

    @PreDestroy
    public void cerrar() {
        if (cliente != null) {
            cliente.close();
        }
        if (presigner != null) {
            presigner.close();
        }
    }

    private Optional<HeadObjectResponse> consultar(String clave, String prefijo) {
        exigirClave(clave, prefijo);
        exigirConfigurado();
        try {
            return Optional.of(cliente.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(clave)
                    .build()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            registrarFallo(clave, e.statusCode());
            throw new IllegalStateException("No se pudo leer el archivo.");
        } catch (SdkException e) {
            registrarSinRespuesta(clave);
            throw new IllegalStateException("No se pudo leer el archivo.");
        }
    }

    private void exigirConfigurado() {
        if (!configurado) {
            throw new IllegalStateException(SIN_CONFIGURACION);
        }
    }

    private static void exigirClave(String clave, String prefijo) {
        if (clave == null || clave.isBlank() || prefijo == null || prefijo.isBlank()
                || clave.contains("..") || clave.contains("\\") || clave.contains("//")
                || clave.startsWith("/") || clave.contains("\r") || clave.contains("\n")
                || !clave.startsWith(prefijo + "/")) {
            throw new IllegalArgumentException("La clave del archivo no es válida.");
        }
    }

    private static boolean enBlanco(String valor) {
        return valor == null || valor.isBlank();
    }

    private static void registrarFallo(String clave, int estado) {
        log.warn("Fallo de R2 en {} (HTTP {}).", clave, estado);
    }

    private static void registrarSinRespuesta(String clave) {
        log.warn("Fallo de R2 en {} (sin respuesta HTTP).", clave);
    }
}
