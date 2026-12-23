package com.chavescr.nexa.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.chavescr.nexa.entity.Usuario;

public interface DirectorioContactoRepository extends Repository<Usuario, Long> {

    // EXISTS mantiene una fila por contacto aunque tenga varios roles o varios hijos en el grupo.
    String FILTRO = """
            from Usuario u join u.direcciones d
            left join u.nivelAcademico n on n.direccion.id = :direccionId
            where d.id = :direccionId
              and exists (select r.id from Usuario p join p.roles r where p.id = u.id and r.nombre in :roles)
              and (:tipo <> 'personal' or u.activo = true)
              and (:medio <> 'correo' or trim(u.email) <> '')
              and (:medio <> 'telefono' or trim(u.telefono) <> '')
              and (:medio <> 'sinTelefono' or coalesce(trim(u.telefono), '') = '')
              and (:grado is null and :seccion = ''
                   or :tipo = 'estudiantes' and (:grado is null or n.grado = :grado)
                      and (:seccion = '' or n.seccion = :seccion)
                   or :tipo = 'padres' and exists (
                       select e.id from Usuario p join p.estudiantes e join e.direcciones de
                       join e.nivelAcademico ne join e.roles re
                       where p.id = u.id and de.id = :direccionId and ne.direccion.id = :direccionId
                         and re.nombre = 'ROLE_ESTUDIANTE' and (:grado is null or ne.grado = :grado)
                         and (:seccion = '' or ne.seccion = :seccion)))
              and (:q = '' or locate(:q, cast(function('translate', lower(
                    case :campo when 'nombre' then u.nombre when 'cedula' then u.cedula
                        when 'correo' then u.email when 'telefono' then u.telefono
                        else concat(u.nombre, '|', coalesce(u.cedula, ''), '|',
                                    coalesce(u.email, ''), '|', coalesce(u.telefono, '')) end),
                    'áéíóúüñ -', 'aeiouun') as string)) > 0)
            """;

    @Query(value = "select u.id " + FILTRO + " order by u.nombre, u.id", countQuery = "select count(u) " + FILTRO)
    Page<Long> buscar(Long direccionId, String tipo, List<String> roles, String campo, String q,
            String medio, Integer grado, String seccion, Pageable pagina);

    // La colección de roles se carga después de paginar para que el límite se aplique en PostgreSQL.
    @Query("""
            select u from Usuario u join u.direcciones d left join fetch u.roles left join fetch u.nivelAcademico
            where d.id = :direccionId and u.id in :ids order by u.nombre, u.id
            """)
    List<Usuario> cargar(Long direccionId, List<Long> ids);
}
