ALTER TABLE classroom_publicaciones ADD COLUMN IF NOT EXISTS rubrica varchar(5000);
ALTER TABLE classroom_adjuntos ADD COLUMN IF NOT EXISTS clave_r2 varchar(500);
