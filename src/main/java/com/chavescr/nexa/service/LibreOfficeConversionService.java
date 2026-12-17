package com.chavescr.nexa.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

@Service
public class LibreOfficeConversionService implements DocumentConversionService {

    private static final Logger log = LoggerFactory.getLogger(LibreOfficeConversionService.class);
    private static final long TIMEOUT_SECONDS = 30;
    private static final String CONFIGURACION = """
            <?xml version="1.0" encoding="UTF-8"?>
            <oor:items xmlns:oor="http://openoffice.org/2001/registry">
              <item oor:path="/org.openoffice.Office.Common/Security/Scripting">
                <prop oor:name="DisableMacrosExecution" oor:op="fuse"><value>true</value></prop>
                <prop oor:name="BlockUntrustedRefererLinks" oor:op="fuse"><value>true</value></prop>
              </item>
            </oor:items>
            """;

    @Override
    public Path convertirAPdf(Path archivoOriginal, Path rutaSalida) {
        Path temporal = null;
        Process proceso = null;
        try {
            // Cada conversión usa su propio perfil, incluso si Nube y Classroom trabajan a la vez.
            temporal = Files.createTempDirectory("nexa-lo-");
            Path perfil = temporal.resolve("perfil");
            Files.createDirectories(perfil.resolve("user"));
            Files.writeString(perfil.resolve("user/registrymodifications.xcu"), CONFIGURACION);
            ProcessBuilder pb = new ProcessBuilder(
                    "libreoffice", "-env:UserInstallation=" + perfil.toUri().toASCIIString(),
                    "--headless", "--norestore", "--convert-to", "pdf",
                    "--outdir", temporal.toString(), archivoOriginal.toAbsolutePath().toString());
            pb.environment().keySet().retainAll(Set.of("PATH", "LANG", "LC_ALL", "TZ", "SystemRoot"));
            pb.environment().put("HOME", temporal.toString());
            pb.directory(temporal.toFile());
            pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            proceso = pb.start();
            if (!proceso.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("La conversión a PDF superó el límite de {} segundos.", TIMEOUT_SECONDS);
                return null;
            }
            if (proceso.exitValue() != 0) {
                log.warn("LibreOffice terminó con código {}.", proceso.exitValue());
                return null;
            }
            Path pdf;
            try (var archivos = Files.list(temporal)) {
                pdf = archivos.filter(p -> p.toString().endsWith(".pdf")).findFirst().orElse(null);
            }
            if (pdf == null || !Files.isRegularFile(pdf) || Files.size(pdf) == 0) {
                log.warn("LibreOffice no generó un PDF.");
                return null;
            }
            return Files.move(pdf, rutaSalida, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Error de E/S en la conversión a PDF: {}", e.getMessage());
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (proceso != null && proceso.isAlive()) {
                proceso.descendants().forEach(ProcessHandle::destroyForcibly);
                proceso.destroyForcibly();
            }
            if (temporal != null) {
                try {
                    FileSystemUtils.deleteRecursively(temporal);
                } catch (IOException e) {
                    log.warn("No se pudo limpiar el directorio de conversión.", e);
                }
            }
        }
    }
}
