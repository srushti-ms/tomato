package com.tomato.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.common.http.HttpLimitErrorWriter;
import com.tomato.common.http.RateLimitFilter;
import com.tomato.common.http.RedisRateLimiter;
import com.tomato.common.http.RequestSizeLimitFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers request hardening filters ahead of the security chain. */
@Configuration
@EnableConfigurationProperties(HttpLimitProperties.class)
public class HttpLimitConfig {
    // Both run before the Spring Security chain so oversized or throttled anonymous
    // requests are refused before authentication work is performed.
    @Bean
    FilterRegistrationBean<RequestSizeLimitFilter> requestBodySizeLimits(
            HttpLimitProperties limits, HttpLimitErrorWriter errors) {
        var registration = new FilterRegistrationBean<>(new RequestSizeLimitFilter(limits, errors));
        registration.setOrder(-300);
        registration.addUrlPatterns("/api/*");
        return registration;
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> requestRateLimits(
            HttpLimitProperties limits, RedisRateLimiter limiter, HttpLimitErrorWriter errors) {
        var registration = new FilterRegistrationBean<>(new RateLimitFilter(limits, limiter, errors));
        registration.setOrder(-290);
        registration.addUrlPatterns("/api/*");
        return registration;
    }

    @Bean
    HttpLimitErrorWriter httpLimitErrorWriter(ObjectMapper mapper) {
        return new HttpLimitErrorWriter(mapper);
    }
}
