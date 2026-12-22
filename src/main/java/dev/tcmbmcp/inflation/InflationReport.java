package dev.tcmbmcp.inflation;

import java.math.BigDecimal;
import java.util.List;

/**
 * Inflation over a range of months.
 *
 * @param source              where the numbers come from
 * @param note                why another source was used, when the preferred one failed; otherwise null
 * @param latestPublishedMonth newest month EVDS has
 * @param startMonth          first month of the range
 * @param endMonth            last month of the range
 * @param rangeChangePercent  price change from the month before startMonth to endMonth, i.e. the inflation
 *                            of the whole range (for Jan..Dec this is that year's inflation)
 * @param months              one point per month
 */
public record InflationReport(String source, String note, String latestPublishedMonth, String startMonth, String endMonth,
        BigDecimal rangeChangePercent, List<InflationPoint> months) {
}
