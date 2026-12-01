-- ════════════════════════════════════════════════════════════════════════════
-- Año del período académico.
--
-- Agrega periodos_academicos.anio para el año lectivo que la persona indica
-- al registrar el período. La fecha de inicio y la fecha de fin deben caer
-- dentro de ese año; la aplicación rechaza el guardado si no es así.
--
-- Los períodos ya existentes toman el año de su fecha de inicio.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea la columna al arrancar
-- si todavía no existe; este script además rellena los registros viejos y deja
-- la columna obligatoria.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-29-anio-periodo-academico.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE periodos_academicos
    ADD COLUMN IF NOT EXISTS anio integer;

UPDATE periodos_academicos
SET anio = EXTRACT(YEAR FROM fecha_inicio)::integer
WHERE anio IS NULL
  AND fecha_inicio IS NOT NULL;

ALTER TABLE periodos_academicos DROP CONSTRAINT IF EXISTS periodos_academicos_anio_check;
ALTER TABLE periodos_academicos ADD CONSTRAINT periodos_academicos_anio_check
    CHECK (anio BETWEEN 1990 AND 2100);

ALTER TABLE periodos_academicos
    ALTER COLUMN anio SET NOT NULL;

COMMIT;
