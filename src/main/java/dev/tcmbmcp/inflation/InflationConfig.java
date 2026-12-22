package dev.tcmbmcp.inflation;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.tcmbmcp.evds.EvdsProperties;

@Configuration
class InflationConfig {

    /** EVDS first when a key is set (exact index); TCMB's public page always works as the fallback. */
    @Bean
    InflationService inflationService(EvdsProperties evds, EvdsCpiSource evdsSource, TcmbPageCpiSource pageSource,
            Clock clock) {
        List<InflationService.NamedSource> sources = new ArrayList<>();
        if (evds.hasApiKey()) {
            sources.add(new InflationService.NamedSource("EVDS", evdsSource));
        }
        sources.add(new InflationService.NamedSource("TCMB consumer prices page", pageSource));
        return new InflationService(sources, evds.cacheTtl(), evds.maxInflationMonths(), clock);
    }
}
