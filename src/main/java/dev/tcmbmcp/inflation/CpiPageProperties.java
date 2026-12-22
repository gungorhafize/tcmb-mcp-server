package dev.tcmbmcp.inflation;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for TCMB's public "Tüketici Fiyatları" (consumer prices) page, the key-free CPI source.
 *
 * @param url            the page
 * @param connectTimeout HTTP connect timeout
 * @param readTimeout    HTTP read timeout
 */
@ConfigurationProperties("cpi-page")
public record CpiPageProperties(
        @DefaultValue("https://www.tcmb.gov.tr/wps/wcm/connect/TR/TCMB+TR/Main+Menu/Istatistikler/Enflasyon+Verileri/Tuketici+Fiyatlari")
        String url,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout) {
}
