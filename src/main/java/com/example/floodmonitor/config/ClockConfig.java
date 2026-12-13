package com.example.floodmonitor.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Zentrale Uhr der Anwendung. Simulation und Warnstufen verwenden diese Uhr statt
 * Instant.now(), damit Tests eine feste oder steuerbare Uhr einsetzen koennen.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
