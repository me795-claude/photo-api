package ru.hse.photochecker;

import java.io.IOException;

import javax.sql.DataSource;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** PostgreSQL 17 в процессе теста: интеграционные тесты идут без Docker. */
@TestConfiguration(proxyBeanMethods = false)
public class EmbeddedPostgresConfig {

    private static EmbeddedPostgres postgres;

    static synchronized EmbeddedPostgres postgres() throws IOException {
        if (postgres == null) {
            postgres = EmbeddedPostgres.builder().start();
        }
        return postgres;
    }

    @Bean
    @Primary
    public DataSource dataSource() throws IOException {
        return postgres().getPostgresDatabase();
    }
}
