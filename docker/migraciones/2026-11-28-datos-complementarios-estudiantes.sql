-- ════════════════════════════════════════════════════════════════════════════
-- Datos complementarios del estudiante (personal, ubicación, académico, salud y póliza).
--
-- Agrega en usuarios y matriculas_estudiantes las columnas de información
-- personal (fecha_nacimiento, genero, nacionalidad), ubicación (provincia,
-- canton, distrito, direccion_exacta), información académica (grado_ingreso,
-- aprobo_prueba_estandarizada, es_plan_nacional, centro_procedencia), salud y
-- apoyos (autoriza_uso_imagen, posee_apoyo_curricular, becado, enfermedad,
-- medicamentos) y póliza (numero_poliza, poliza_rige, poliza_vence), además de
-- telefono en matriculas_estudiantes (en usuarios ya existía).
--
-- Requiere haber aplicado antes 2026-11-26-nombres-separados-estudiantes.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea las columnas al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-28-datos-complementarios-estudiantes.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

ALTER TABLE usuarios
    ADD COLUMN IF NOT EXISTS fecha_nacimiento date,
    ADD COLUMN IF NOT EXISTS genero varchar(30),
    ADD COLUMN IF NOT EXISTS nacionalidad varchar(80),
    ADD COLUMN IF NOT EXISTS provincia varchar(60),
    ADD COLUMN IF NOT EXISTS canton varchar(80),
    ADD COLUMN IF NOT EXISTS distrito varchar(80),
    ADD COLUMN IF NOT EXISTS direccion_exacta varchar(300),
    ADD COLUMN IF NOT EXISTS grado_ingreso integer,
    ADD COLUMN IF NOT EXISTS aprobo_prueba_estandarizada varchar(20),
    ADD COLUMN IF NOT EXISTS es_plan_nacional boolean,
    ADD COLUMN IF NOT EXISTS centro_procedencia varchar(150),
    ADD COLUMN IF NOT EXISTS autoriza_uso_imagen boolean,
    ADD COLUMN IF NOT EXISTS posee_apoyo_curricular boolean,
    ADD COLUMN IF NOT EXISTS becado boolean,
    ADD COLUMN IF NOT EXISTS enfermedad varchar(300),
    ADD COLUMN IF NOT EXISTS medicamentos varchar(300),
    ADD COLUMN IF NOT EXISTS numero_poliza varchar(60),
    ADD COLUMN IF NOT EXISTS poliza_rige date,
    ADD COLUMN IF NOT EXISTS poliza_vence date;

ALTER TABLE matriculas_estudiantes
    ADD COLUMN IF NOT EXISTS fecha_nacimiento date,
    ADD COLUMN IF NOT EXISTS genero varchar(30),
    ADD COLUMN IF NOT EXISTS nacionalidad varchar(80),
    ADD COLUMN IF NOT EXISTS telefono varchar(30),
    ADD COLUMN IF NOT EXISTS provincia varchar(60),
    ADD COLUMN IF NOT EXISTS canton varchar(80),
    ADD COLUMN IF NOT EXISTS distrito varchar(80),
    ADD COLUMN IF NOT EXISTS direccion_exacta varchar(300),
    ADD COLUMN IF NOT EXISTS grado_ingreso integer,
    ADD COLUMN IF NOT EXISTS aprobo_prueba_estandarizada varchar(20),
    ADD COLUMN IF NOT EXISTS es_plan_nacional boolean,
    ADD COLUMN IF NOT EXISTS centro_procedencia varchar(150),
    ADD COLUMN IF NOT EXISTS autoriza_uso_imagen boolean,
    ADD COLUMN IF NOT EXISTS posee_apoyo_curricular boolean,
    ADD COLUMN IF NOT EXISTS becado boolean,
    ADD COLUMN IF NOT EXISTS enfermedad varchar(300),
    ADD COLUMN IF NOT EXISTS medicamentos varchar(300),
    ADD COLUMN IF NOT EXISTS numero_poliza varchar(60),
    ADD COLUMN IF NOT EXISTS poliza_rige date,
    ADD COLUMN IF NOT EXISTS poliza_vence date;

-- Backfill idempotente del grado de ingreso a partir de la sección asignada
UPDATE matriculas_estudiantes m
SET grado_ingreso = n.grado
FROM niveles_academicos n
WHERE m.nivel_academico_id = n.id
  AND m.grado_ingreso IS NULL;

UPDATE usuarios u
SET grado_ingreso = n.grado
FROM niveles_academicos n
WHERE u.nivel_academico_id = n.id
  AND u.grado_ingreso IS NULL;

COMMIT;
