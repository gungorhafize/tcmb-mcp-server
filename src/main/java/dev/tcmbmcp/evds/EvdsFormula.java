package dev.tcmbmcp.evds;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Transformations EVDS can apply to a series (its {@code formulas} parameter). */
public enum EvdsFormula {
    LEVEL(0),
    PERCENT_CHANGE(1),
    DIFFERENCE(2),
    ANNUAL_PERCENT_CHANGE(3),
    ANNUAL_DIFFERENCE(4),
    PERCENT_CHANGE_FROM_YEAR_END(5),
    DIFFERENCE_FROM_YEAR_END(6),
    MOVING_AVERAGE(7),
    MOVING_SUM(8);

    private final int code;

    EvdsFormula(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    /** Lenient parse: case-insensitive, '-' or ' ' for '_'; null or blank means "not given". */
    public static EvdsFormula parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String name = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown formula '" + value + "'. Use one of: "
                    + Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", ")) + ".");
        }
    }
}
