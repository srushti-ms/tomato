package com.tomato.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PostgisVerification implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public PostgisVerification(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        Boolean available = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_available_extensions WHERE name = 'postgis')", Boolean.class);
        Boolean enabled = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'postgis')", Boolean.class);
        if (!Boolean.TRUE.equals(available) || !Boolean.TRUE.equals(enabled)) {
            throw new IllegalStateException("PostGIS must be available and enabled in the configured database");
        }
    }
}
