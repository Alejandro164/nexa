-- Permisos de Nube Nexa por rol en cada dirección + índices de aislamiento por dirección.
-- Inicialmente solo ROLE_DIRECTOR (además de ROLE_ADMIN, que siempre conserva acceso total)
-- tiene todos los permisos activos; el resto de roles inician sin acceso.

CREATE TABLE IF NOT EXISTS nube_permiso_rol (
    id              BIGSERIAL PRIMARY KEY,
    direccion_id    BIGINT NOT NULL REFERENCES direcciones(id) ON DELETE CASCADE,
    rol             VARCHAR(40) NOT NULL,
    puede_ver       BOOLEAN NOT NULL DEFAULT FALSE,
    puede_ver_todos BOOLEAN NOT NULL DEFAULT FALSE,
    puede_subir     BOOLEAN NOT NULL DEFAULT FALSE,
    puede_modificar BOOLEAN NOT NULL DEFAULT FALSE,
    puede_eliminar  BOOLEAN NOT NULL DEFAULT FALSE,
    puede_compartir BOOLEAN NOT NULL DEFAULT FALSE,
    actualizado_en  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_nube_permiso_rol_dir_rol UNIQUE (direccion_id, rol)
);

CREATE INDEX IF NOT EXISTS idx_nube_permiso_rol_direccion
    ON nube_permiso_rol (direccion_id);

INSERT INTO nube_permiso_rol (
    direccion_id, rol,
    puede_ver, puede_ver_todos, puede_subir, puede_modificar, puede_eliminar, puede_compartir
)
SELECT d.id, 'ROLE_DIRECTOR', TRUE, TRUE, TRUE, TRUE, TRUE, TRUE
FROM direcciones d
WHERE NOT EXISTS (
    SELECT 1 FROM nube_permiso_rol p
    WHERE p.direccion_id = d.id AND p.rol = 'ROLE_DIRECTOR'
);

ALTER TABLE nube_nodos
    ADD COLUMN IF NOT EXISTS descripcion VARCHAR(800);

CREATE INDEX IF NOT EXISTS idx_nube_nodos_dir_padre
    ON nube_nodos (direccion_id, padre_id);

CREATE INDEX IF NOT EXISTS idx_nube_nodos_dir_url
    ON nube_nodos (direccion_id, url_archivo);
