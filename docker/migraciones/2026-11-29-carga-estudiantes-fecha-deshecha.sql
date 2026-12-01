-- ════════════════════════════════════════════════════════════════════════════
-- Fecha de rollback (deshacer) en cargas de estudiantes.
--
-- Agrega la columna fecha_deshecha a cargas_estudiantes para registrar cuándo
-- se deshizo una importación.
--
-- Requiere haber aplicado antes 2026-11-29-carga-estudiantes.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea la columna al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-29-carga-estudiantes-fecha-deshecha.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE cargas_estudiantes
    ADD COLUMN IF NOT EXISTS fecha_deshecha timestamp;

COMMIT;
