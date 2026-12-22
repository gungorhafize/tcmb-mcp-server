package dev.tcmbmcp.evds;

import java.time.LocalDate;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A request for one EVDS series.
 *
 * @param seriesCode EVDS series code, e.g. TP.TUKFIY2025.GENEL
 * @param start      first day (inclusive)
 * @param end        last day (inclusive)
 * @param formula    transformation EVDS applies, or null for the plain level
 * @param frequency  frequency to convert to, or null for the series' own frequency
 */
public record EvdsQuery(String seriesCode, LocalDate start, LocalDate end, EvdsFormula formula,
        EvdsFrequency frequency) {

    /** EVDS codes are letters, digits, dots and underscores; nothing else may reach the URL. */
    private static final Pattern SERIES_CODE = Pattern.compile("[A-Za-z0-9_.]{1,64}");

    public EvdsQuery {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        seriesCode = seriesCode == null ? "" : seriesCode.trim();
        if (!SERIES_CODE.matcher(seriesCode).matches()) {
            throw new IllegalArgumentException("'" + seriesCode + "' is not an EVDS series code. "
                    + "Codes look like TP.TUKFIY2025.GENEL or TP.DK.USD.A.YTL.");
        }
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("startDate " + start + " is after endDate " + end + ".");
        }
    }

    public static EvdsQuery level(String seriesCode, LocalDate start, LocalDate end) {
        return new EvdsQuery(seriesCode, start, end, null, null);
    }
}
