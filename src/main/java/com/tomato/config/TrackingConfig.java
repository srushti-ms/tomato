package com.tomato.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class TrackingConfig {
    @Bean Clock trackingClock() { return Clock.systemUTC(); }
}
