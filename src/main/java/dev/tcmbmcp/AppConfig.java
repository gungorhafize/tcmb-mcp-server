package dev.tcmbmcp;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class AppConfig {

    /** TCMB publishes on Istanbul time, so "today" must be evaluated there. */
    static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    @Bean
    Clock clock() {
        return Clock.system(ISTANBUL);
    }
}
