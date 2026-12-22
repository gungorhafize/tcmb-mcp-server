package dev.tcmbmcp.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** A daily TCMB exchange rate bulletin. {@code rates} is keyed by ISO currency code, in TCMB's order. */
public record RateBulletin(LocalDate date, String bulletinNo, Map<String, CurrencyRate> rates) {

    public RateBulletin {
        // keep TCMB's own ordering of currencies
        rates = Collections.unmodifiableMap(new LinkedHashMap<>(rates));
    }

    public Optional<CurrencyRate> rate(String code) {
        return Optional.ofNullable(rates.get(code));
    }
}
