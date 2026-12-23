package com.tomato.config;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InfrastructureConfigurationValidator {
    public InfrastructureConfigurationValidator(
            @Value("${spring.datasource.url}") String databaseUrl,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password}") String password,
            @Value("${spring.data.redis.url}") String redisUrl) {
        if (databaseUrl == null || !databaseUrl.startsWith("jdbc:postgresql://")
                || username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException("Configure the PostgreSQL JDBC URL, username and password");
        }
        // Avoid a fallback to localhost when the Redis URL is missing or malformed.
        try {
            URI uri = URI.create(redisUrl);
            if (!("rediss".equals(uri.getScheme()) || "redis".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getPort() < 1) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Configure a valid REDIS_URL with scheme, host and port");
        }
    }
}
