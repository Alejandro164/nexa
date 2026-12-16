package com.chavescr.nexa.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.chavescr.nexa.entity.ClassroomComentario;

@Repository
public interface ClassroomComentarioRepository extends JpaRepository<ClassroomComentario, Long> {
    @EntityGraph(attributePaths = { "autor" })
    Slice<ClassroomComentario> findByPublicacionIdAndIdLessThanOrderByIdDesc(Long publicacionId, Long antesDe,
            Pageable pagina);

    long countByPublicacionId(Long publicacionId);
}
