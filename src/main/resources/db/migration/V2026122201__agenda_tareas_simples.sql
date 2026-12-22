-- Conservar los datos históricos sin exigir esos campos para planes y tareas nuevos.
DO $agenda$
DECLARE
    columna record;
BEGIN
    FOR columna IN
        SELECT table_schema, table_name, column_name FROM information_schema.columns
        WHERE table_schema = current_schema() AND is_nullable = 'NO'
          AND ((table_name = 'planes_trabajo' AND column_name = 'objetivo')
            OR (table_name = 'tareas_plan_trabajo'
                AND column_name IN ('fecha_limite', 'prioridad', 'recordatorio', 'recordatorio_enviado')))
    LOOP
        EXECUTE format('ALTER TABLE %I.%I ALTER COLUMN %I DROP NOT NULL',
                       columna.table_schema, columna.table_name, columna.column_name);
    END LOOP;
END;
$agenda$;
