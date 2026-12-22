package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.tcmbmcp.model.CurrencyRate;
import dev.tcmbmcp.model.RateBulletin;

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

    /** One line of {@code bulletin}. A null {@code requestedDate} means the latest bulletin was asked for. */
    public static RateQuote of(RateBulletin bulletin, CurrencyRate r, LocalDate requestedDate) {
        return new RateQuote(r.code(), r.nameTr(), r.nameEn(), r.unit(),
                r.forexBuying(), r.forexSelling(), r.banknoteBuying(), r.banknoteSelling(),
                bulletin.date(), bulletin.bulletinNo(), requestedDate == null ? bulletin.date() : requestedDate);
    }
}
