package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Rates for one currency, in Turkish lira per {@code unit} units.
 * {@code bulletinDate} can be earlier than {@code requestedDate} on weekends and holidays.
 */
public record RateQuote(
        String currency,
        String nameTr,
        String nameEn,
        int unit,
        BigDecimal forexBuying,
        BigDecimal forexSelling,
        BigDecimal banknoteBuying,
        BigDecimal banknoteSelling,
        LocalDate bulletinDate,
        String bulletinNo,
        LocalDate requestedDate) {
}
