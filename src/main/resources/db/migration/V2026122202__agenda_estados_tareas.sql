-- El esquema inicial de desarrollo y las versiones posteriores usaban estados distintos.
DO $agenda$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'tareas_plan_trabajo'::regclass
          AND conname = 'ck_agenda_tarea_estado'
    ) THEN
        ALTER TABLE tareas_plan_trabajo
            DROP CONSTRAINT IF EXISTS tareas_plan_trabajo_estado_check,
            DROP CONSTRAINT IF EXISTS tareas_proyecto_estado_check;

        UPDATE tareas_plan_trabajo
        SET estado = CASE
            WHEN estado IN ('EN_EJECUCION', 'EN_REVISION', 'EN_CORRECCION', 'EN_PROGRESO') THEN 'EN_PROCESO'
            WHEN estado = 'COMPLETADA' THEN 'FINALIZADO'
            WHEN estado = 'VENCIDA' THEN 'PENDIENTE'
        END
        WHERE estado IN ('EN_EJECUCION', 'EN_REVISION', 'EN_CORRECCION', 'EN_PROGRESO', 'COMPLETADA', 'VENCIDA');

        ALTER TABLE tareas_plan_trabajo ADD CONSTRAINT ck_agenda_tarea_estado
            CHECK (estado IN ('PENDIENTE', 'EN_PROCESO', 'FINALIZADO'));
    END IF;
END;
$agenda$;
