-- Permite registrar y formalizar estudiantes sin correo electrónico
ALTER TABLE usuarios ALTER COLUMN email DROP NOT NULL;
