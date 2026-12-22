package dev.tcmbmcp.evds;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Frequencies EVDS can convert a series to (its {@code frequency} parameter). */
public enum EvdsFrequency {
    DAILY(1),
    BUSINESS_DAY(2),
    WEEKLY(3),
    BIWEEKLY(4),
    MONTHLY(5),
    QUARTERLY(6),
    SEMIANNUAL(7),
    ANNUAL(8);

    private final int code;

    EvdsFrequency(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    /** Lenient parse: case-insensitive, '-' or ' ' for '_'; null or blank means "not given". */
    public static EvdsFrequency parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String name = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown frequency '" + value + "'. Use one of: "
                    + Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", ")) + ".");
        }
    }
}
