-- Registro de consumo y costo estimado del Chat Asistente (DeepSeek) por institución/dirección.
-- Cada fila representa una consulta o tarea del asistente (puede agrupar varias llamadas HTTP
-- internas: clasificador, vueltas de herramientas y respuesta final), conservando el desglose
-- exacto de tokens, costos calculados con tarifas vigentes al momento y detalle paso a paso.

CREATE TABLE IF NOT EXISTS asistente_consumo (
    id                       BIGSERIAL PRIMARY KEY,
    institucion_id           BIGINT REFERENCES instituciones(id) ON DELETE SET NULL,
    direccion_id             BIGINT NOT NULL REFERENCES direcciones(id) ON DELETE CASCADE,
    direccion_nombre         VARCHAR(300),
    usuario_id               BIGINT REFERENCES usuarios(id) ON DELETE SET NULL,
    usuario_nombre           VARCHAR(150),
    usuario_rol              VARCHAR(100),
    modelo                   VARCHAR(80) NOT NULL,
    tipo_operacion           VARCHAR(40) NOT NULL,
    estado                   VARCHAR(30) NOT NULL,
    franja_tarifa            VARCHAR(20) NOT NULL,
    cantidad_llamadas        INTEGER NOT NULL DEFAULT 1,
    prompt_cache_hit_tokens  BIGINT NOT NULL DEFAULT 0,
    prompt_cache_miss_tokens BIGINT NOT NULL DEFAULT 0,
    completion_tokens        BIGINT NOT NULL DEFAULT 0,
    reasoning_tokens         BIGINT NOT NULL DEFAULT 0,
    total_tokens             BIGINT NOT NULL DEFAULT 0,
    costo_entrada_hit_usd    NUMERIC(14, 8) NOT NULL DEFAULT 0,
    costo_entrada_miss_usd   NUMERIC(14, 8) NOT NULL DEFAULT 0,
    costo_salida_usd         NUMERIC(14, 8) NOT NULL DEFAULT 0,
    costo_estimado_usd       NUMERIC(14, 8) NOT NULL DEFAULT 0,
    ahorro_cache_usd         NUMERIC(14, 8) NOT NULL DEFAULT 0,
    duracion_ms              BIGINT NOT NULL DEFAULT 0,
    herramientas             VARCHAR(500),
    extracto_consulta        VARCHAR(240),
    detalle_llamadas_json    TEXT,
    creado_en                TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_asistente_consumo_direccion_fecha
    ON asistente_consumo (direccion_id, creado_en DESC);

CREATE INDEX IF NOT EXISTS idx_asistente_consumo_institucion_fecha
    ON asistente_consumo (institucion_id, creado_en DESC);
