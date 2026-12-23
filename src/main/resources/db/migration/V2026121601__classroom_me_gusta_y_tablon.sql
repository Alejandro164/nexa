CREATE TABLE IF NOT EXISTS classroom_me_gusta (
    publicacion_id bigint NOT NULL REFERENCES classroom_publicaciones (id) ON DELETE CASCADE,
    usuario_id bigint NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    PRIMARY KEY (publicacion_id, usuario_id)
);

CREATE INDEX IF NOT EXISTS idx_classroom_publicaciones_clase_id_desc
    ON classroom_publicaciones (clase_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_classroom_comentarios_publicacion_id_desc
    ON classroom_comentarios (publicacion_id, id DESC);
