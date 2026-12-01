-- ════════════════════════════════════════════════════════════════════════════
-- Relación estudiante–año lectivo.
--
-- El período deja de vivir en usuarios.anio_matricula. Cada estudiante puede
-- estar en varios años sin duplicar su ficha. El año es el de los períodos de
-- Configuración académica (el primer o el cuarto período de un mismo año cuentan
-- como ese año).
--
-- Los estudiantes que ya tenían año de matrícula quedan asociados a ese año.
-- La columna usuarios.anio_matricula se conserva por si hay datos viejos; la
-- aplicación ya no la usa para el expediente.
--
-- Prod usa spring.jpa.hibernate.ddl-auto=validate, así que esto debe aplicarse
-- ANTES de desplegar esta versión. En dev Hibernate crea la tabla al arrancar
-- si todavía no existe; este script además copia los años que ya estaban en
-- el estudiante.
--
-- Es idempotente: se puede ejecutar más de una vez.
-- Uso (en el servidor de prod):
--   psql -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -f 2026-11-29-estudiante-periodos.sql
-- ════════════════════════════════════════════════════════════════════════════

BEGIN;

CREATE TABLE IF NOT EXISTS estudiante_periodos (
    id            bigserial PRIMARY KEY,
    direccion_id  bigint NOT NULL REFERENCES direcciones (id) ON DELETE CASCADE,
    estudiante_id bigint NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    anio          integer NOT NULL,
    CONSTRAINT uk_estudiante_periodo_direccion_estudiante_anio
        UNIQUE (direccion_id, estudiante_id, anio),
    CONSTRAINT estudiante_periodos_anio_check
        CHECK (anio BETWEEN 1990 AND 2100)
);

INSERT INTO estudiante_periodos (direccion_id, estudiante_id, anio)
SELECT ud.direccion_id, u.id, u.anio_matricula
FROM usuarios u
JOIN usuario_direcciones ud ON ud.usuario_id = u.id
JOIN usuario_roles ur ON ur.usuario_id = u.id
JOIN roles r ON r.id = ur.rol_id
WHERE r.nombre = 'ROLE_ESTUDIANTE'
  AND u.anio_matricula IS NOT NULL
  AND u.anio_matricula BETWEEN 1990 AND 2100
  AND NOT EXISTS (
      SELECT 1
      FROM estudiante_periodos ep
      WHERE ep.direccion_id = ud.direccion_id
        AND ep.estudiante_id = u.id
        AND ep.anio = u.anio_matricula
  );

ALTER TABLE estudiante_periodos DROP CONSTRAINT IF EXISTS estudiante_periodos_anio_check;
ALTER TABLE estudiante_periodos ADD CONSTRAINT estudiante_periodos_anio_check
    CHECK (anio BETWEEN 1990 AND 2100);

DO $$
DECLARE
    restriccion record;
BEGIN
    FOR restriccion IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = 'public'
          AND rel.relname = 'estudiante_periodos'
          AND con.contype = 'f'
    LOOP
        EXECUTE format('ALTER TABLE estudiante_periodos DROP CONSTRAINT %I', restriccion.conname);
    END LOOP;
END $$;

ALTER TABLE estudiante_periodos
    ADD CONSTRAINT fk_estudiante_periodo_direccion
    FOREIGN KEY (direccion_id) REFERENCES direcciones (id) ON DELETE CASCADE;

ALTER TABLE estudiante_periodos
    ADD CONSTRAINT fk_estudiante_periodo_estudiante
    FOREIGN KEY (estudiante_id) REFERENCES usuarios (id) ON DELETE CASCADE;

COMMIT;
