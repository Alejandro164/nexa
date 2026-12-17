package com.chavescr.nexa.service;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;
import org.springframework.util.ConcurrentLruCache;

/**
 * Cursor de avisos por participante en la instancia actual. Al reiniciar o expulsar una entrada
 * se inicia otra secuencia, para que una pestaña antigua vuelva a consultar su bandeja.
 */
@Component
public class VersionMensajeria {

    private final ConcurrentLruCache<Long, AtomicLong> versiones = new ConcurrentLruCache<>(8192,
            id -> new AtomicLong(ThreadLocalRandom.current().nextLong(Long.MAX_VALUE)));

    public long actual(Long usuario) {
        return versiones.get(usuario).get();
    }

    public long avanzar(Long usuario) {
        return versiones.get(usuario).incrementAndGet();
    }
}
