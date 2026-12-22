package dev.tcmbmcp.model;

import java.math.BigDecimal;

/**
 * One currency line of a TCMB bulletin. Prices are in Turkish lira for {@code unit} units
 * of the currency (JPY, for example, is quoted per 100). A price TCMB does not publish is null.
 */
public record CurrencyRate(
        String code,
        String nameTr,
        String nameEn,
        int unit,
        BigDecimal forexBuying,
        BigDecimal forexSelling,
        BigDecimal banknoteBuying,
        BigDecimal banknoteSelling) {

    public BigDecimal price(RateType type) {
        return switch (type) {
            case FOREX_BUYING -> forexBuying;
            case FOREX_SELLING -> forexSelling;
            case BANKNOTE_BUYING -> banknoteBuying;
            case BANKNOTE_SELLING -> banknoteSelling;
        };
    }
}
