-- ════════════════════════════════════════════════════════════════════════════
-- Marca de materia especial en el catálogo de materias.
--
-- Agrega la columna especial (boolean NOT NULL DEFAULT false) en materias para
-- distinguir las materias especiales. Las materias existentes quedan marcadas
-- como no especiales (false).
--
-- No requiere migraciones previas distintas al esquema base de materias.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea la columna al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-30-materia-especial.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE materias
    ADD COLUMN IF NOT EXISTS especial boolean NOT NULL DEFAULT false;

UPDATE materias
SET especial = false
WHERE especial IS NULL;

ALTER TABLE materias
    ALTER COLUMN especial SET DEFAULT false,
    ALTER COLUMN especial SET NOT NULL;

COMMIT;
