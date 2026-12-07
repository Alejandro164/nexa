-- Conversaciones diarias del Chat de Inicio por usuario y dirección.
-- Cada día (hora de Costa Rica) inicia una conversación nueva para mantener acotado el contexto
-- enviado al modelo (solo un resumen breve del día anterior + mensajes de hoy), mientras la
-- interfaz muestra el historial continuo paginado.

CREATE TABLE IF NOT EXISTS asistente_conversacion (
    id                    BIGSERIAL PRIMARY KEY,
    usuario_id            BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    direccion_id          BIGINT NOT NULL REFERENCES direcciones(id) ON DELETE CASCADE,
    fecha                 DATE NOT NULL,
    resumen_dia_anterior  TEXT,
    resumen_resuelto      BOOLEAN NOT NULL DEFAULT FALSE,
    creado_en             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_asistente_conversacion_usuario_dir_fecha UNIQUE (usuario_id, direccion_id, fecha)
);

CREATE INDEX IF NOT EXISTS idx_asistente_conversacion_usuario_dir_fecha
    ON asistente_conversacion (usuario_id, direccion_id, fecha DESC);

CREATE TABLE IF NOT EXISTS asistente_mensaje (
    id               BIGSERIAL PRIMARY KEY,
    conversacion_id  BIGINT NOT NULL REFERENCES asistente_conversacion(id) ON DELETE CASCADE,
    rol              VARCHAR(20) NOT NULL,
    texto            TEXT NOT NULL,
    es_error         BOOLEAN NOT NULL DEFAULT FALSE,
    consulta_nexa    BOOLEAN NOT NULL DEFAULT FALSE,
    creado_en        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_asistente_mensaje_conversacion_id
    ON asistente_mensaje (conversacion_id, id);
