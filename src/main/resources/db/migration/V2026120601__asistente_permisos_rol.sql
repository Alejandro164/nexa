-- Permisos configurables del Chat de Inicio por rol (matriz global, la edita solo System Config
-- desde Configuración -> Integraciones -> Asistente).
-- La semilla reproduce EXACTAMENTE el acceso que cada rol ya tenía cuando el permiso estaba
-- escrito en el código (grupos esGestion / esStaffEscolar / veEscolar y casos especiales):
--   TODOS           = los seis roles
--   GESTION         = ADMIN, DIRECTOR, SYSTEM_CONFIG
--   PLATAFORMA      = solo SYSTEM_CONFIG
--   ESCOLAR         = ADMIN, DIRECTOR, DOCENTE, PADRE, ESTUDIANTE
--   STAFF           = ADMIN, DIRECTOR, DOCENTE
--   GESTION_ESCOLAR = ADMIN, DIRECTOR
-- Cada combinación rol-herramienta queda con fila explícita (permitido true/false), para que la
-- matriz guardada no dependa de valores por defecto una vez aplicada la migración.

CREATE TABLE IF NOT EXISTS asistente_permiso_rol (
    id            BIGSERIAL PRIMARY KEY,
    rol           VARCHAR(30) NOT NULL,
    herramienta   VARCHAR(60) NOT NULL,
    permitido     BOOLEAN NOT NULL,
    actualizado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_asistente_permiso_rol UNIQUE (rol, herramienta)
);

CREATE INDEX IF NOT EXISTS idx_asistente_permiso_rol_herramienta
    ON asistente_permiso_rol (herramienta);

WITH roles(rol) AS (
    VALUES ('ROLE_ADMIN'), ('ROLE_DIRECTOR'), ('ROLE_DOCENTE'),
           ('ROLE_PADRE'), ('ROLE_ESTUDIANTE'), ('ROLE_SYSTEM_CONFIG')
),
defectos(herramienta, roles_permitidos) AS (
    VALUES
        ('resumen_de_hoy',            'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE|ROLE_SYSTEM_CONFIG'),
        ('mis_notificaciones',        'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE|ROLE_SYSTEM_CONFIG'),
        ('rendimiento_del_periodo',   'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_SYSTEM_CONFIG'),
        ('instituciones_y_direcciones','ROLE_SYSTEM_CONFIG'),
        ('accesos_recientes',         'ROLE_SYSTEM_CONFIG'),
        ('agenda',                    'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('clases_de_classroom',       'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('publicaciones_de_clase',    'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('horario_de_la_semana',      'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('lecciones_del_dia',         'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('buscar_estudiantes',        'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('resumen_de_estudiante',     'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('mensajes',                  'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('comunicados',               'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('nube_nexa',                 'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE|ROLE_PADRE|ROLE_ESTUDIANTE'),
        ('planes_de_trabajo',         'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('recordatorios',             'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('estructura_academica',      'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('docentes_y_asignaciones',   'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('incidentes_de_conducta',    'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('contactos_externos',        'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('nota_de_conducta',          'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('desglose_de_notas',         'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('detalle_de_materia',        'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('ausencias_del_periodo',     'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('llamadas_de_atencion',      'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('boletas_del_estudiante',    'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('detalle_de_conducta',       'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('carga_academica',           'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('promedio_de_materia',       'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('historial_de_cambios',      'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('subgrupos',                 'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('asistencia_de_estudiante',  'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('entregas_academicas',       'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('contacto',                  'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('solicitudes',               'ROLE_ADMIN|ROLE_DIRECTOR|ROLE_DOCENTE'),
        ('envio_de_notas_pendientes', 'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('matriculas',                'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('asistencia_del_personal',   'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('bitacora_direccion',        'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('oficios',                   'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('personal',                  'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('regimen_disciplinario',     'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('visitas',                   'ROLE_ADMIN|ROLE_DIRECTOR'),
        ('retiros_del_dia',           'ROLE_ADMIN|ROLE_DIRECTOR')
)
INSERT INTO asistente_permiso_rol (rol, herramienta, permitido)
SELECT r.rol, d.herramienta,
       ('|' || d.roles_permitidos || '|') LIKE ('%|' || r.rol || '|%')
FROM roles r CROSS JOIN defectos d
ON CONFLICT (rol, herramienta) DO NOTHING;
