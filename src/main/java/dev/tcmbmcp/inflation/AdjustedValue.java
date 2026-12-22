package dev.tcmbmcp.inflation;

import java.math.BigDecimal;

/**
 * An amount of Turkish lira moved from the prices of one month to those of another.
 *
 * @param amount                        lira in fromMonth
 * @param fromMonth                     yyyy-MM
 * @param toMonth                       yyyy-MM
 * @param adjustedAmount                lira in toMonth with the same purchasing power
 * @param factor                        CPI(toMonth) / CPI(fromMonth)
 * @param cumulativeInflationPercent    price change between the two months
 * @param averageAnnualInflationPercent compounded yearly rate, given when the months are a year or more apart
 * @param months                        months from fromMonth to toMonth
 * @param source                        where the numbers come from
 * @param note                          why another source was used, when the preferred one failed
 */
public record AdjustedValue(BigDecimal amount, String fromMonth, String toMonth, BigDecimal adjustedAmount,
        BigDecimal factor, BigDecimal cumulativeInflationPercent, BigDecimal averageAnnualInflationPercent,
        long months, String source, String note) {
}
