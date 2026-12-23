package com.tomato.config;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
@ConfigurationProperties("tomato.jwt")
public record JwtProperties(String secret, @DefaultValue("1h") Duration expiration) {}
