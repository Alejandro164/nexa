-- ════════════════════════════════════════════════════════════════════════════
-- Vínculo N:M entre estudiantes / matrículas y materias especiales.
--
-- Permite asignar N materias especiales por estudiante desde los formularios y
-- fichas de Expedientes, Prematrícula y Matrícula, y transferirlas al
-- expediente cuando se completa la matrícula.
--
-- Requiere haber aplicado antes 2026-11-26-matriculas-estudiantes.sql y
-- 2026-11-30-materia-especial.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea las tablas al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-30-estudiante-materias-especiales.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

CREATE TABLE IF NOT EXISTS estudiante_materias_especiales (
    estudiante_id bigint NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    materia_id    bigint NOT NULL REFERENCES materias(id) ON DELETE CASCADE,
    PRIMARY KEY (estudiante_id, materia_id)
);

CREATE INDEX IF NOT EXISTS idx_est_mat_esp_materia
    ON estudiante_materias_especiales (materia_id);

CREATE TABLE IF NOT EXISTS matricula_materias_especiales (
    matricula_id bigint NOT NULL REFERENCES matriculas_estudiantes(id) ON DELETE CASCADE,
    materia_id   bigint NOT NULL REFERENCES materias(id) ON DELETE CASCADE,
    PRIMARY KEY (matricula_id, materia_id)
);

CREATE INDEX IF NOT EXISTS idx_mat_mat_esp_materia
    ON matricula_materias_especiales (materia_id);

COMMIT;
