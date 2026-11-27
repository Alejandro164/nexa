-- ════════════════════════════════════════════════════════════════════════════
-- Campos separados de nombre y apellidos para estudiantes.
--
-- Agrega primer_nombre, segundo_nombre, primer_apellido y segundo_apellido en
-- usuarios y matriculas_estudiantes (solo aplica a estudiantes; la columna
-- nombre se conserva sincronizada para compatibilidad con todos los módulos y
-- los padres/encargados siguen usando nombre completo tal como responde Hacienda).
--
-- Requiere haber aplicado antes 2026-11-26-matricula-padres.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea las columnas al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-26-nombres-separados-estudiantes.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE usuarios
    ADD COLUMN IF NOT EXISTS primer_nombre varchar(50),
    ADD COLUMN IF NOT EXISTS segundo_nombre varchar(50),
    ADD COLUMN IF NOT EXISTS primer_apellido varchar(50),
    ADD COLUMN IF NOT EXISTS segundo_apellido varchar(50);

ALTER TABLE matriculas_estudiantes
    ADD COLUMN IF NOT EXISTS primer_nombre varchar(50),
    ADD COLUMN IF NOT EXISTS segundo_nombre varchar(50),
    ADD COLUMN IF NOT EXISTS primer_apellido varchar(50),
    ADD COLUMN IF NOT EXISTS segundo_apellido varchar(50);

-- Backfill idempotente para estudiantes existentes en usuarios
WITH partes AS (
    SELECT u.id,
           regexp_split_to_array(trim(u.nombre), '\s+') AS p
    FROM usuarios u
    WHERE u.primer_nombre IS NULL
      AND EXISTS (
          SELECT 1
          FROM usuario_roles ur
          JOIN roles r ON r.id = ur.rol_id
          WHERE ur.usuario_id = u.id
            AND r.nombre = 'ROLE_ESTUDIANTE'
      )
)
UPDATE usuarios u
SET primer_nombre = LEFT(partes.p[1], 50),
    segundo_nombre = CASE
        WHEN array_length(partes.p, 1) >= 4
            THEN LEFT(array_to_string(partes.p[2:array_length(partes.p, 1) - 2], ' '), 50)
        ELSE NULL
    END,
    primer_apellido = CASE
        WHEN array_length(partes.p, 1) = 2 THEN LEFT(partes.p[2], 50)
        WHEN array_length(partes.p, 1) >= 3 THEN LEFT(partes.p[array_length(partes.p, 1) - 1], 50)
        ELSE NULL
    END,
    segundo_apellido = CASE
        WHEN array_length(partes.p, 1) >= 3 THEN LEFT(partes.p[array_length(partes.p, 1)], 50)
        ELSE NULL
    END
FROM partes
WHERE u.id = partes.id;

-- Backfill idempotente para registros existentes en matriculas_estudiantes
WITH partes AS (
    SELECT m.id,
           regexp_split_to_array(trim(m.nombre), '\s+') AS p
    FROM matriculas_estudiantes m
    WHERE m.primer_nombre IS NULL
)
UPDATE matriculas_estudiantes m
SET primer_nombre = LEFT(partes.p[1], 50),
    segundo_nombre = CASE
        WHEN array_length(partes.p, 1) >= 4
            THEN LEFT(array_to_string(partes.p[2:array_length(partes.p, 1) - 2], ' '), 50)
        ELSE NULL
    END,
    primer_apellido = CASE
        WHEN array_length(partes.p, 1) = 2 THEN LEFT(partes.p[2], 50)
        WHEN array_length(partes.p, 1) >= 3 THEN LEFT(partes.p[array_length(partes.p, 1) - 1], 50)
        ELSE NULL
    END,
    segundo_apellido = CASE
        WHEN array_length(partes.p, 1) >= 3 THEN LEFT(partes.p[array_length(partes.p, 1)], 50)
        ELSE NULL
    END
FROM partes
WHERE m.id = partes.id;

COMMIT;
