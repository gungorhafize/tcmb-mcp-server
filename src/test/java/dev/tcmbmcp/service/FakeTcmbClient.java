package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.tcmbmcp.client.TcmbClient;
import dev.tcmbmcp.model.CurrencyRate;
import dev.tcmbmcp.model.RateBulletin;

/** In-memory TCMB with a request log, so tests can check caching. */
class FakeTcmbClient implements TcmbClient {

    final Map<LocalDate, RateBulletin> bulletins = new HashMap<>();
    final List<LocalDate> requestedDates = new ArrayList<>();
    int latestCalls;
    RateBulletin latest;

    @Override
    public RateBulletin fetchLatest() {
        latestCalls++;
        return latest;
    }

    @Override
    public Optional<RateBulletin> fetchForDate(LocalDate date) {
        requestedDates.add(date);
        return Optional.ofNullable(bulletins.get(date));
    }

    /** Adds a bulletin with USD, EUR, JPY (per 100) and XDR (forex buying only). */
    RateBulletin add(LocalDate date, String usd, String eur) {
        Map<String, CurrencyRate> rates = new LinkedHashMap<>();
        rates.put("USD", rate("USD", 1, usd));
        rates.put("EUR", rate("EUR", 1, eur));
        rates.put("JPY", rate("JPY", 100, "31.6926"));
        rates.put("XDR", new CurrencyRate("XDR", "ÖZEL ÇEKME HAKKI", "SDR", 1, new BigDecimal("68.2662"), null, null, null));
        RateBulletin b = new RateBulletin(date, "2026/" + date.getDayOfYear(), rates);
        bulletins.put(date, b);
        return b;
    }

    private static CurrencyRate rate(String code, int unit, String buying) {
        BigDecimal b = new BigDecimal(buying);
        return new CurrencyRate(code, code, code, unit, b, b.add(new BigDecimal("0.1")),
                b.subtract(new BigDecimal("0.05")), b.add(new BigDecimal("0.2")));
    }
}
