package dev.tcmbmcp.tool;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import dev.tcmbmcp.evds.EvdsClient;
import dev.tcmbmcp.evds.EvdsFormula;
import dev.tcmbmcp.evds.EvdsFrequency;
import dev.tcmbmcp.evds.EvdsQuery;
import dev.tcmbmcp.evds.Observation;
import dev.tcmbmcp.inflation.AdjustedValue;
import dev.tcmbmcp.inflation.InflationReport;
import dev.tcmbmcp.inflation.InflationService;

/**
 * Inflation and statistics tools. The inflation tools work without a key (TCMB's public consumer prices page)
 * and use EVDS when EVDS_API_KEY is set; get_evds_series always needs the key.
 */
@Component
public class EvdsTools {

    private static final Pattern YEAR_MONTH = Pattern.compile("(\\d{4})-(\\d{1,2})(?:-\\d{1,2})?");
    private static final Pattern MONTH_YEAR = Pattern.compile("(?:\\d{1,2}\\.)?(\\d{1,2})\\.(\\d{4})");

    private static final String MONTH_HELP = "Month as yyyy-MM, e.g. 2020-01.";

    private final InflationService inflation;
    private final EvdsClient evds;
    private final Clock clock;

    public EvdsTools(InflationService inflation, EvdsClient evds, Clock clock) {
        this.inflation = inflation;
        this.evds = evds;
        this.clock = clock;
    }

    public record SeriesView(String seriesCode, String formula, String frequency, int count,
            List<Observation> observations) {
    }

    @McpTool(name = "get_inflation",
            description = "Turkish consumer price inflation (TÜFE, published by TURKSTAT, served by TCMB): "
                    + "for each month the CPI level, the monthly change and the annual change (the headline "
                    + "inflation rate), plus the change over the whole range. Without dates it returns the "
                    + "latest 12 published months.",
            annotations = @McpAnnotations(title = "Turkish CPI inflation", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public InflationReport getInflation(
            @McpToolParam(description = MONTH_HELP + " Defaults to 11 months before endMonth.", required = false)
            String startMonth,
            @McpToolParam(description = MONTH_HELP + " Defaults to the latest published month.", required = false)
            String endMonth) {
        return inflation.inflation(parseMonth(startMonth, "startMonth"), parseMonth(endMonth, "endMonth"));
    }

    @McpTool(name = "inflation_adjusted_value",
            description = "What an amount of Turkish lira from one month is worth in another month's prices, "
                    + "using the consumer price index (TÜFE). Example: 1000 TL in 2020-01 equals how many TL "
                    + "today? Also returns the cumulative and average annual inflation between the months.",
            annotations = @McpAnnotations(title = "Inflation-adjusted lira", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public AdjustedValue inflationAdjustedValue(
            @McpToolParam(description = "Amount in Turkish lira, e.g. 1000.") BigDecimal amount,
            @McpToolParam(description = "Month the amount is from. " + MONTH_HELP) String fromMonth,
            @McpToolParam(description = "Month to express it in. " + MONTH_HELP
                    + " Defaults to the latest published month.", required = false) String toMonth) {
        return inflation.adjust(amount, parseMonth(fromMonth, "fromMonth"), parseMonth(toMonth, "toMonth"));
    }

    @McpTool(name = "get_evds_series",
            description = "Raw values of any series in TCMB's statistics service EVDS, by series code "
                    + "(e.g. TP.TUKFIY2025.GENEL for CPI, TP.DK.USD.A.YTL for the USD buying rate). EVDS can "
                    + "apply a formula (e.g. ANNUAL_PERCENT_CHANGE) and convert the frequency. At most 1000 "
                    + "values are returned; for longer ranges EVDS keeps the newest ones. Needs the EVDS_API_KEY "
                    + "environment variable.",
            annotations = @McpAnnotations(title = "EVDS series", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public SeriesView getEvdsSeries(
            @McpToolParam(description = "EVDS series code, e.g. TP.TUKFIY2025.GENEL.") String seriesCode,
            @McpToolParam(description = "First day, yyyy-MM-dd or dd.MM.yyyy.") String startDate,
            @McpToolParam(description = "Last day, yyyy-MM-dd or dd.MM.yyyy. Defaults to today.", required = false)
            String endDate,
            @McpToolParam(description = "LEVEL (default), PERCENT_CHANGE, DIFFERENCE, ANNUAL_PERCENT_CHANGE, "
                    + "ANNUAL_DIFFERENCE, PERCENT_CHANGE_FROM_YEAR_END, DIFFERENCE_FROM_YEAR_END, "
                    + "MOVING_AVERAGE or MOVING_SUM.", required = false) String formula,
            @McpToolParam(description = "DAILY, BUSINESS_DAY, WEEKLY, BIWEEKLY, MONTHLY, QUARTERLY, SEMIANNUAL "
                    + "or ANNUAL. Defaults to the series' own frequency.", required = false) String frequency) {
        LocalDate start = ExchangeRateTools.parseDate(startDate, "startDate");
        if (start == null) {
            throw new IllegalArgumentException("startDate is required, e.g. 2025-01-01.");
        }
        LocalDate end = ExchangeRateTools.parseDate(endDate, "endDate");
        EvdsFormula f = EvdsFormula.parse(formula);
        EvdsFrequency q = EvdsFrequency.parse(frequency);
        EvdsQuery query = new EvdsQuery(seriesCode, start, end != null ? end : LocalDate.now(clock), f, q);
        List<Observation> observations = evds.fetch(query);
        return new SeriesView(query.seriesCode(), f == null ? EvdsFormula.LEVEL.name() : f.name(),
                q == null ? "SERIES_DEFAULT" : q.name(), observations.size(), observations);
    }

    /** Accepts yyyy-MM, yyyy-M, yyyy-MM-dd, MM.yyyy and dd.MM.yyyy. Null or blank returns null. */
    static YearMonth parseMonth(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        Matcher m = YEAR_MONTH.matcher(v);
        int year;
        int month;
        if (m.matches()) {
            year = Integer.parseInt(m.group(1));
            month = Integer.parseInt(m.group(2));
        } else if ((m = MONTH_YEAR.matcher(v)).matches()) {
            year = Integer.parseInt(m.group(2));
            month = Integer.parseInt(m.group(1));
        } else {
            throw new IllegalArgumentException(field + " '" + value + "' is not a month. Use yyyy-MM, e.g. 2020-01.");
        }
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException(field + " '" + value + "' has no month " + month + ".");
        }
        return YearMonth.of(year, month);
    }
}
