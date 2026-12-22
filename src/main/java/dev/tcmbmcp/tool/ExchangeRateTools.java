package dev.tcmbmcp.tool;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import dev.tcmbmcp.model.RateBulletin;
import dev.tcmbmcp.model.RateType;
import dev.tcmbmcp.service.Conversion;
import dev.tcmbmcp.service.ExchangeRateService;
import dev.tcmbmcp.service.RateHistory;
import dev.tcmbmcp.service.RateQuote;

/** The MCP tools this server exposes. Each one is read-only and calls TCMB. */
@Component
public class ExchangeRateTools {

    private static final DateTimeFormatter TURKISH_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private static final String DATE_HELP =
            "Date as yyyy-MM-dd (or dd.MM.yyyy). Leave empty for the latest bulletin. "
                    + "On weekends and holidays the previous business day's bulletin is used.";
    private static final String RATE_TYPE_HELP =
            "FOREX_BUYING (default, döviz alış), FOREX_SELLING (döviz satış), "
                    + "BANKNOTE_BUYING (efektif alış) or BANKNOTE_SELLING (efektif satış).";

    private final ExchangeRateService service;

    public ExchangeRateTools(ExchangeRateService service) {
        this.service = service;
    }

    public record BulletinView(LocalDate bulletinDate, String bulletinNo, List<RateQuote> rates) {
    }

    @McpTool(name = "get_exchange_rates",
            description = "All exchange rates published by the Central Bank of the Republic of Türkiye (TCMB) "
                    + "for one day, in Turkish lira. Prices are per `unit` units (JPY is quoted per 100).",
            annotations = @McpAnnotations(title = "TCMB exchange rates", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public BulletinView getExchangeRates(
            @McpToolParam(description = DATE_HELP, required = false) String date) {
        LocalDate requested = parseDate(date, "date");
        RateBulletin bulletin = service.bulletinFor(requested);
        // Build every line from this one bulletin: a missing bulletin for today is not cached,
        // so looking it up again per currency would ask TCMB each time.
        List<RateQuote> rates = bulletin.rates().values().stream()
                .map(rate -> RateQuote.of(bulletin, rate, requested))
                .toList();
        return new BulletinView(bulletin.date(), bulletin.bulletinNo(), rates);
    }

    @McpTool(name = "get_exchange_rate",
            description = "TCMB rates for a single currency against Turkish lira: forex and banknote, "
                    + "buying and selling.",
            annotations = @McpAnnotations(title = "TCMB rate for one currency", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public RateQuote getExchangeRate(
            @McpToolParam(description = "ISO 4217 currency code, e.g. USD, EUR, GBP.") String currency,
            @McpToolParam(description = DATE_HELP, required = false) String date) {
        return service.quote(currency, parseDate(date, "date"));
    }

    @McpTool(name = "convert_currency",
            description = "Convert an amount between two currencies using TCMB rates. "
                    + "TRY (Turkish lira) is allowed on either side; other pairs are crossed through TRY.",
            annotations = @McpAnnotations(title = "Convert with TCMB rates", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public Conversion convertCurrency(
            @McpToolParam(description = "Amount to convert, e.g. 1500 or 99.90.") BigDecimal amount,
            @McpToolParam(description = "Currency to convert from, e.g. USD or TRY.") String from,
            @McpToolParam(description = "Currency to convert to, e.g. TRY or EUR.") String to,
            @McpToolParam(description = DATE_HELP, required = false) String date,
            @McpToolParam(description = RATE_TYPE_HELP, required = false) String rateType) {
        return service.convert(amount, from, to, parseDate(date, "date"), RateType.parse(rateType));
    }

    @McpTool(name = "get_rate_history",
            description = "Daily TCMB rates for one currency over a date range (at most 92 days), with "
                    + "first/last/min/max and the percentage change. Days without a bulletin are skipped.",
            annotations = @McpAnnotations(title = "TCMB rate history", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public RateHistory getRateHistory(
            @McpToolParam(description = "ISO 4217 currency code, e.g. USD.") String currency,
            @McpToolParam(description = "First day, yyyy-MM-dd or dd.MM.yyyy.") String startDate,
            @McpToolParam(description = "Last day, yyyy-MM-dd or dd.MM.yyyy.") String endDate,
            @McpToolParam(description = RATE_TYPE_HELP, required = false) String rateType) {
        return service.history(currency, parseDate(startDate, "startDate"), parseDate(endDate, "endDate"),
                RateType.parse(rateType));
    }

    static LocalDate parseDate(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        try {
            return v.contains(".") ? LocalDate.parse(v, TURKISH_DATE) : LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " '" + value + "' is not a date. Use yyyy-MM-dd, e.g. 2026-12-21.");
        }
    }
}
