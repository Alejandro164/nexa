-- ════════════════════════════════════════════════════════════════════════════
-- Historial de cargas de estudiantes desde Excel.
--
-- Crea cargas_estudiantes, el detalle de matrículas y encargados creados por
-- cada carga, y la columna carga_estudiantes_id en matriculas_estudiantes
-- para saber qué borrador nació de una importación.
--
-- El detalle no lleva clave foránea hacia la matrícula ni hacia el usuario:
-- borrar el borrador desde Matrícula, o al deshacer la carga, no queda
-- bloqueado por el historial. La columna de la matrícula sí apunta a la carga.
--
-- Requiere haber aplicado antes 2026-11-26-matriculas-estudiantes.sql.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea las tablas al arrancar.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-29-carga-estudiantes.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

CREATE TABLE IF NOT EXISTS cargas_estudiantes (
    id bigserial PRIMARY KEY,
    direccion_id bigint NOT NULL REFERENCES direcciones (id),
    realizado_por_id bigint REFERENCES usuarios (id),
    nombre_archivo varchar(255) NOT NULL,
    fecha timestamp NOT NULL,
    exitosos integer NOT NULL DEFAULT 0,
    fallidos integer NOT NULL DEFAULT 0,
    estado varchar(20) NOT NULL,
    ruta_errores varchar(500),
    nombre_archivo_errores varchar(255),
    resumen_deshacer varchar(1000)
);

CREATE TABLE IF NOT EXISTS carga_estudiante_matriculas (
    id bigserial PRIMARY KEY,
    carga_id bigint NOT NULL REFERENCES cargas_estudiantes (id),
    matricula_id bigint,
    nombre varchar(100) NOT NULL,
    cedula varchar(30),
    anio_matricula integer,
    resultado varchar(20) NOT NULL DEFAULT 'CREADO'
);

CREATE TABLE IF NOT EXISTS carga_estudiante_encargados (
    id bigserial PRIMARY KEY,
    carga_id bigint NOT NULL REFERENCES cargas_estudiantes (id),
    usuario_id bigint,
    nombre varchar(100) NOT NULL,
    cedula varchar(30),
    resultado varchar(20) NOT NULL DEFAULT 'CREADO'
);

ALTER TABLE matriculas_estudiantes
    ADD COLUMN IF NOT EXISTS carga_estudiantes_id bigint;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_matricula_carga_estudiantes') THEN
        ALTER TABLE matriculas_estudiantes
            ADD CONSTRAINT fk_matricula_carga_estudiantes
            FOREIGN KEY (carga_estudiantes_id) REFERENCES cargas_estudiantes (id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_matricula_carga_estudiantes
    ON matriculas_estudiantes (carga_estudiantes_id);

CREATE INDEX IF NOT EXISTS idx_carga_estudiante_matriculas_carga
    ON carga_estudiante_matriculas (carga_id);

CREATE INDEX IF NOT EXISTS idx_carga_estudiante_encargados_carga
    ON carga_estudiante_encargados (carga_id);

COMMIT;
