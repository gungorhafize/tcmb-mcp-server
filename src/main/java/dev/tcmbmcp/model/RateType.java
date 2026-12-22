package dev.tcmbmcp.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** The four prices TCMB publishes for each currency. */
public enum RateType {
    /** Döviz alış: the reference rate used for most official and tax purposes. */
    FOREX_BUYING,
    /** Döviz satış. */
    FOREX_SELLING,
    /** Efektif alış (cash). */
    BANKNOTE_BUYING,
    /** Efektif satış (cash). */
    BANKNOTE_SELLING;

    public static RateType parse(String value) {
        if (value == null || value.isBlank()) {
            return FOREX_BUYING;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown rate type '" + value + "'. Use one of: "
                    + Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", ")));
        }
    }
}
