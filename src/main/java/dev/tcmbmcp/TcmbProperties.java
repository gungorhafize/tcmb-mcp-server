package dev.tcmbmcp;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for talking to the TCMB exchange rate service.
 *
 * @param baseUrl          root of the TCMB rate files, e.g. https://www.tcmb.gov.tr/kurlar
 * @param connectTimeout   HTTP connect timeout
 * @param readTimeout      HTTP read timeout
 * @param latestCacheTtl   how long the "latest bulletin" stays cached
 * @param maxLookbackDays  how many days to walk back when a date has no bulletin (weekends, holidays)
 * @param maxHistoryDays   widest date range accepted by the history tool
 */
@ConfigurationProperties("tcmb")
public record TcmbProperties(
        @DefaultValue("https://www.tcmb.gov.tr/kurlar") String baseUrl,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("10s") Duration readTimeout,
        @DefaultValue("10m") Duration latestCacheTtl,
        @DefaultValue("10") int maxLookbackDays,
        @DefaultValue("92") int maxHistoryDays) {
}
