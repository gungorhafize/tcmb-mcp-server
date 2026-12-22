package dev.tcmbmcp.inflation;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.NavigableMap;

/**
 * Monthly consumer prices from one source.
 *
 * @param source         where the numbers come from, in words the assistant can pass on
 * @param index          a price index per month; only ratios between months are meaningful
 * @param monthlyPercent published monthly changes, used instead of computed ones when present
 * @param annualPercent  published annual changes, used instead of computed ones when present
 */
public record CpiData(String source, NavigableMap<YearMonth, BigDecimal> index,
        Map<YearMonth, BigDecimal> monthlyPercent, Map<YearMonth, BigDecimal> annualPercent) {
}
