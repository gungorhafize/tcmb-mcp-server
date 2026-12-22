package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.tcmbmcp.model.RateType;

/** A currency's rate over a date range, with a short summary. Prices are per {@code unit} units. */
public record RateHistory(
        String currency,
        int unit,
        RateType rateType,
        LocalDate startDate,
        LocalDate endDate,
        List<Point> points,
        Summary summary) {

    public record Point(LocalDate date, BigDecimal price) {
    }

    public record Summary(
            int observations,
            Point first,
            Point last,
            Point min,
            Point max,
            BigDecimal changePercent) {
    }
}
