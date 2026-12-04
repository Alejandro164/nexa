-- Razón social, dirección regional MEP, circuito (2 dígitos) y ubicación
-- geográfica CR (provincia, cantón, distrito) en instituciones y direcciones.
-- Flyway ejecuta este script dentro de una transacción propia de PostgreSQL.

ALTER TABLE instituciones
    ADD COLUMN IF NOT EXISTS razon_social varchar(300),
    ADD COLUMN IF NOT EXISTS direccion_regional varchar(40),
    ADD COLUMN IF NOT EXISTS circuito varchar(2),
    ADD COLUMN IF NOT EXISTS provincia varchar(60),
    ADD COLUMN IF NOT EXISTS canton varchar(80),
    ADD COLUMN IF NOT EXISTS distrito varchar(80);

ALTER TABLE instituciones DROP CONSTRAINT IF EXISTS instituciones_circuito_check;
ALTER TABLE instituciones ADD CONSTRAINT instituciones_circuito_check
    CHECK (circuito IS NULL OR circuito ~ '^[0-9]{2}$');

ALTER TABLE direcciones
    ADD COLUMN IF NOT EXISTS razon_social varchar(300),
    ADD COLUMN IF NOT EXISTS direccion_regional varchar(40),
    ADD COLUMN IF NOT EXISTS circuito varchar(2),
    ADD COLUMN IF NOT EXISTS provincia varchar(60),
    ADD COLUMN IF NOT EXISTS canton varchar(80),
    ADD COLUMN IF NOT EXISTS distrito varchar(80);

ALTER TABLE direcciones DROP CONSTRAINT IF EXISTS direcciones_circuito_check;
ALTER TABLE direcciones ADD CONSTRAINT direcciones_circuito_check
    CHECK (circuito IS NULL OR circuito ~ '^[0-9]{2}$');
