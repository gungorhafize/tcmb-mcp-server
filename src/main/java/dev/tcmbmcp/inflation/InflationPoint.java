package dev.tcmbmcp.inflation;

import java.math.BigDecimal;

/**
 * Consumer prices for one month.
 *
 * @param month                 yyyy-MM
 * @param index                 price index level; only ratios between months are meaningful
 * @param monthlyChangePercent  change against the previous month, null when that month is unknown
 * @param annualChangePercent   change against the same month a year earlier (the headline inflation rate)
 */
public record InflationPoint(String month, BigDecimal index, BigDecimal monthlyChangePercent,
        BigDecimal annualChangePercent) {
}
