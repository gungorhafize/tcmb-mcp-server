package dev.tcmbmcp.evds;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for TCMB's statistics service EVDS (Elektronik Veri Dağıtım Sistemi).
 *
 * @param baseUrl        root of the EVDS web service
 * @param apiKey         personal EVDS API key; read from the EVDS_API_KEY environment variable
 * @param connectTimeout HTTP connect timeout
 * @param readTimeout    HTTP read timeout
 * @param cacheTtl       how long downloaded CPI data stays cached (EVDS updates once a day)
 * @param cpiSeries      CPI index series, newest base first; older ones are chained onto it
 * @param maxInflationMonths widest month range accepted by the inflation tool
 */
@ConfigurationProperties("evds")
public record EvdsProperties(
        @DefaultValue("https://evds3.tcmb.gov.tr/igmevdsms-dis") String baseUrl,
        String apiKey,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("30s") Duration readTimeout,
        @DefaultValue("6h") Duration cacheTtl,
        @DefaultValue({"TP.TUKFIY2025.GENEL", "TP.FG.J0"}) List<String> cpiSeries,
        @DefaultValue("120") int maxInflationMonths) {

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}
