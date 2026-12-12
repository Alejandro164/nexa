package com.chavescr.nexa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.chavescr.nexa.dto.EstudianteFamiliar;
import com.chavescr.nexa.entity.Usuario;

import jakarta.persistence.LockModeType;

public interface FamiliaresRepository extends Repository<Usuario, Long> {

    interface Encargado {
        Long getId();
        String getNombre();
        String getCedula();
        String getEmail();
        String getTelefono();
        boolean getActivo();
    }

    // PostgreSQL translate elimina espacios y guiones y simplifica tildes sin requerir la extensión unaccent.
    String COINCIDE_ESTUDIANTE = """
            locate(:q, cast(function('translate', lower(concat(e.nombre, '|', coalesce(e.cedula, ''))),
                'áéíóúüñ -', 'aeiouun') as string)) > 0
            """;

    // Paginar encargados antes de cargar sus vínculos evita dividir una familia entre páginas.
    String FILTRO = """
            from Usuario p join p.direcciones d join p.roles r
            where d.id = :direccionId and r.nombre = 'ROLE_PADRE'
              and exists (
                select e.id from Usuario u join u.estudiantes e join e.direcciones de join e.roles re
                where u.id = p.id and de.id = :direccionId and re.nombre = 'ROLE_ESTUDIANTE'
                  and (:q = '' or locate(:q, cast(function('translate',
                       lower(concat(p.nombre, '|', coalesce(p.cedula, ''), '|', coalesce(p.email, ''), '|', coalesce(p.telefono, ''))),
                       'áéíóúüñ -', 'aeiouun') as string)) > 0
                       or
            """ + COINCIDE_ESTUDIANTE + """
                  )
              )
            """;

    @Query(value = """
            select p.id as id, p.nombre as nombre, p.cedula as cedula, p.email as email,
                   p.telefono as telefono, p.activo as activo
            """ + FILTRO + " order by p.nombre, p.id", countQuery = "select count(p) " + FILTRO)
    Page<Encargado> listar(Long direccionId, String q, Pageable pagina);

    @Query("""
            select new com.chavescr.nexa.dto.EstudianteFamiliar(
                p.id, e.id, e.nombre, e.cedula, e.usuario, n.grado, n.seccion, e.activo)
            from Usuario p join p.direcciones dp join p.estudiantes e join e.direcciones d join e.roles r
            left join e.nivelAcademico n on n.direccion.id = :direccionId
            where p.id in :ids and dp.id = :direccionId and d.id = :direccionId and r.nombre = 'ROLE_ESTUDIANTE'
            order by p.id, e.nombre, e.id
            """)
    List<EstudianteFamiliar> estudiantesDe(Long direccionId, Collection<Long> ids);

    @Query("""
            select new com.chavescr.nexa.dto.EstudianteFamiliar(
                p.id, e.id, e.nombre, e.cedula, e.usuario, n.grado, n.seccion, e.activo)
            from Usuario p join p.direcciones dp join p.roles rp,
                 Usuario e join e.direcciones d join e.roles r
                 left join e.nivelAcademico n on n.direccion.id = :direccionId
            where p.id = :padreId and dp.id = :direccionId and rp.nombre = 'ROLE_PADRE'
              and d.id = :direccionId and r.nombre = 'ROLE_ESTUDIANTE' and e.activo = true
              and e.id <> p.id and e not member of p.estudiantes
              and
            """ + COINCIDE_ESTUDIANTE + """
            order by e.nombre, e.id
            """)
    List<EstudianteFamiliar> buscarDisponibles(Long direccionId, Long padreId, String q, Pageable limite);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from Usuario p where p.id = :padreId and exists (
                select d.id from Usuario u join u.direcciones d join u.roles r
                where u.id = p.id and d.id = :direccionId and r.nombre = 'ROLE_PADRE')
            """)
    Optional<Usuario> bloquearEncargado(Long direccionId, Long padreId);
}
