package com.tomato.config;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Request hardening limits. Keys are exact request paths; values are bytes for body limits
 * and requests per window for rate limits. Both maps are empty by default so deployments
 * opt in per endpoint through application.yml.
 */
@ConfigurationProperties("tomato.http")
public record HttpLimitProperties(
        @DefaultValue("{}") Map<String, Integer> bodyLimits,
        @DefaultValue("{}") Map<String, Integer> rateLimits,
        @DefaultValue("60000") long rateWindowMs) {

    public Integer bodyLimit(String path) { return bodyLimits.get(path); }
    public Integer rateLimit(String path) { return rateLimits.get(path); }
}
