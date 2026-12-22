package dev.tcmbmcp.inflation;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;

/**
 * Inflation from the consumer price index (TÜFE). The data comes from the first source that answers;
 * when an earlier one fails, the answer says so in {@code note}.
 */
public class InflationService {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** A source with a short label for notes, e.g. "EVDS". */
    public record NamedSource(String label, CpiSource source) {
    }

    private final List<NamedSource> sources;
    private final Duration cacheTtl;
    private final int maxMonths;
    private final Clock clock;

    private volatile Loaded cached;

    private record Loaded(CpiData data, String note, Instant fetchedAt) {
    }

    public InflationService(List<NamedSource> sources, Duration cacheTtl, int maxMonths, Clock clock) {
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("at least one CPI source is needed");
        }
        this.sources = List.copyOf(sources);
        this.cacheTtl = cacheTtl;
        this.maxMonths = maxMonths;
        this.clock = clock;
    }

    public InflationReport inflation(YearMonth start, YearMonth end) {
        Loaded loaded = load();
        CpiData data = loaded.data();
        NavigableMap<YearMonth, BigDecimal> index = data.index();
        YearMonth latest = index.lastKey();
        YearMonth to = end != null ? end : latest;
        YearMonth from = start != null ? start : to.minusMonths(11);
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("startMonth " + from + " is after endMonth " + to + ".");
        }
        requireKnown(index, to, "endMonth");
        requireKnown(index, from, "startMonth");
        long span = ChronoUnit.MONTHS.between(from, to) + 1;
        if (span > maxMonths) {
            throw new IllegalArgumentException("Range is " + span + " months; the maximum is " + maxMonths
                    + ". Split it into smaller ranges.");
        }
        List<InflationPoint> points = new ArrayList<>();
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            BigDecimal level = index.get(m);
            if (level == null) {
                continue; // a gap in the data: skip the month rather than invent it
            }
            BigDecimal monthly = data.monthlyPercent().get(m);
            BigDecimal annual = data.annualPercent().get(m);
            points.add(new InflationPoint(m.toString(), level.setScale(4, RoundingMode.HALF_UP),
                    monthly != null ? monthly : percentChange(index.get(m.minusMonths(1)), level),
                    annual != null ? annual : percentChange(index.get(m.minusMonths(12)), level)));
        }
        return new InflationReport(data.source(), loaded.note(), latest.toString(), from.toString(), to.toString(),
                percentChange(index.get(from.minusMonths(1)), index.get(to)), points);
    }

    public AdjustedValue adjust(java.math.BigDecimal amount, YearMonth from, YearMonth to) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("amount must be zero or more.");
        }
        if (from == null) {
            throw new IllegalArgumentException("fromMonth is required, e.g. 2020-01.");
        }
        Loaded loaded = load();
        NavigableMap<YearMonth, BigDecimal> index = loaded.data().index();
        YearMonth target = to != null ? to : index.lastKey();
        BigDecimal factor = requireKnown(index, target, "toMonth").divide(requireKnown(index, from, "fromMonth"), MC);
        long months = ChronoUnit.MONTHS.between(from, target);
        BigDecimal annual = null;
        if (Math.abs(months) >= 12) {
            double yearly = Math.pow(factor.doubleValue(), 12.0 / months) - 1;
            annual = BigDecimal.valueOf(yearly * 100).setScale(2, RoundingMode.HALF_UP);
        }
        return new AdjustedValue(amount, from.toString(), target.toString(),
                amount.multiply(factor, MC).setScale(2, RoundingMode.HALF_UP),
                factor.setScale(6, RoundingMode.HALF_UP),
                factor.subtract(BigDecimal.ONE).multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP),
                annual, months, loaded.data().source(), loaded.note());
    }

    /** The CPI index of the source that answered, downloaded at most once per cache period. */
    NavigableMap<YearMonth, BigDecimal> index() {
        return load().data().index();
    }

    private Loaded load() {
        Loaded c = cached;
        Instant now = clock.instant();
        if (c != null && c.fetchedAt().plus(cacheTtl).isAfter(now)) {
            return c;
        }
        List<String> failures = new ArrayList<>();
        RuntimeException last = null;
        for (NamedSource s : sources) {
            try {
                CpiData data = s.source().load();
                String note = failures.isEmpty() ? null : String.join(" ", failures) + " Used " + s.label() + " instead.";
                c = new Loaded(data, note, now);
                cached = c;
                return c;
            } catch (RuntimeException e) {
                failures.add(s.label() + " failed: " + e.getMessage());
                last = e;
            }
        }
        if (failures.size() == 1) {
            throw last;
        }
        throw new IllegalStateException("No CPI source answered. " + String.join(" ", failures), last);
    }

    private static BigDecimal requireKnown(NavigableMap<YearMonth, BigDecimal> index, YearMonth month, String field) {
        BigDecimal level = index.get(month);
        if (level == null) {
            if (month.isAfter(index.lastKey())) {
                throw new IllegalArgumentException(field + " " + month + " is not published yet. The latest month "
                        + "with CPI data is " + index.lastKey() + ".");
            }
            throw new IllegalArgumentException(field + " " + month + " has no CPI data. Data covers "
                    + index.firstKey() + " to " + index.lastKey() + ".");
        }
        return level;
    }

    private static BigDecimal percentChange(BigDecimal before, BigDecimal after) {
        if (before == null || after == null) {
            return null;
        }
        return after.divide(before, MC).subtract(BigDecimal.ONE).multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP);
    }
}
