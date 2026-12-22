ALTER TABLE tareas_plan_trabajo
    ADD COLUMN IF NOT EXISTS direccion_id bigint REFERENCES direcciones(id),
    ADD COLUMN IF NOT EXISTS responsable_independiente_id bigint REFERENCES usuarios(id);

UPDATE tareas_plan_trabajo t SET direccion_id = p.direccion_id
FROM planes_trabajo p WHERE t.plan_trabajo_id = p.id AND t.direccion_id IS NULL;

ALTER TABLE tareas_plan_trabajo
    ALTER COLUMN direccion_id SET NOT NULL,
    ALTER COLUMN plan_trabajo_id DROP NOT NULL;

CREATE INDEX IF NOT EXISTS idx_tareas_direccion_fecha ON tareas_plan_trabajo (direccion_id, fecha_limite);
