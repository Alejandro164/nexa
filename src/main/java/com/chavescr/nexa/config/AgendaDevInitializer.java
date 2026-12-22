package com.chavescr.nexa.config;

import javax.sql.DataSource;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** En dev Hibernate agrega las columnas, pero no rellena la dirección ni quita el NOT NULL del plan. */
@Component
@Profile("dev")
public class AgendaDevInitializer implements ApplicationRunner {
    private final DataSource dataSource;

    public AgendaDevInitializer(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        boolean pendiente = new JdbcTemplate(dataSource).queryForObject("""
                select exists (select 1 from information_schema.columns
                    where table_schema = current_schema() and table_name = 'tareas_plan_trabajo'
                      and ((column_name = 'direccion_id' and is_nullable = 'YES')
                        or (column_name = 'plan_trabajo_id' and is_nullable = 'NO')))
                """, Boolean.class);
        if (pendiente) {
            new ResourceDatabasePopulator(new ClassPathResource(
                    "db/migration/V2026122101__agenda_tareas_independientes.sql")).execute(dataSource);
        }
    }
}
