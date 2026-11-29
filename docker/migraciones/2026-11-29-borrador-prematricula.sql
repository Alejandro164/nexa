-- ════════════════════════════════════════════════════════════════════════════
-- Distingue borradores de prematrícula vs. borradores de matrícula.
--
-- Agrega la columna borrador_prematricula en matriculas_estudiantes para saber
-- si un registro en estado BORRADOR proviene de una prematrícula o de una
-- matrícula, manteniendo los borradores existentes como borradores de matrícula
-- (false).
--
-- Requiere haber aplicado antes 2026-11-26-matriculas-estudiantes.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea la columna al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-29-borrador-prematricula.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE matriculas_estudiantes
    ADD COLUMN IF NOT EXISTS borrador_prematricula boolean DEFAULT false;

UPDATE matriculas_estudiantes
SET borrador_prematricula = false
WHERE borrador_prematricula IS NULL;

COMMIT;
