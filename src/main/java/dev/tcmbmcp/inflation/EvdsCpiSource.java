package dev.tcmbmcp.inflation;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import org.springframework.stereotype.Component;

import dev.tcmbmcp.evds.EvdsClient;
import dev.tcmbmcp.evds.EvdsException;
import dev.tcmbmcp.evds.EvdsProperties;
import dev.tcmbmcp.evds.EvdsQuery;
import dev.tcmbmcp.evds.Observation;

/**
 * The CPI index from EVDS. TURKSTAT rebased the index to 2025=100 and archived the 2003=100 series,
 * so the series in {@link EvdsProperties#cpiSeries()} are chained: the first one is kept as it is,
 * and months only another series has are rescaled at a month both share.
 */
@Component
public class EvdsCpiSource implements CpiSource {

    private static final MathContext MC = MathContext.DECIMAL64;
    /** The 2003=100 series starts here; nothing older is needed. */
    private static final LocalDate EARLIEST = LocalDate.of(2003, 1, 1);

    private final EvdsClient client;
    private final EvdsProperties props;
    private final Clock clock;

    public EvdsCpiSource(EvdsClient client, EvdsProperties props, Clock clock) {
        this.client = client;
        this.props = props;
        this.clock = clock;
    }

    @Override
    public CpiData load() {
        List<NavigableMap<YearMonth, BigDecimal>> series = new ArrayList<>();
        List<String> used = new ArrayList<>();
        LocalDate today = LocalDate.now(clock);
        for (String code : props.cpiSeries()) {
            NavigableMap<YearMonth, BigDecimal> s = monthly(client.fetch(EvdsQuery.level(code, EARLIEST, today)));
            if (!s.isEmpty()) {
                used.add(code);
            }
            series.add(s);
        }
        NavigableMap<YearMonth, BigDecimal> index = chain(series);
        if (index.isEmpty()) {
            throw new EvdsException("EVDS returned no CPI data for " + String.join(", ", props.cpiSeries()) + ".");
        }
        String source = "TCMB EVDS, CPI series " + used.get(0)
                + (used.size() > 1 ? " (older months chained from " + String.join(", ", used.subList(1, used.size())) + ")" : "");
        return new CpiData(source, index, Map.of(), Map.of());
    }

    static NavigableMap<YearMonth, BigDecimal> monthly(List<Observation> observations) {
        NavigableMap<YearMonth, BigDecimal> out = new TreeMap<>();
        for (Observation o : observations) {
            if (o.date() != null && o.value() != null && o.value().signum() > 0) {
                out.put(YearMonth.from(o.date()), o.value());
            }
        }
        return out;
    }

    /**
     * Joins series into one. The first non-empty series is the base. Each later one fills only the months
     * before the result's first month and after its last, rescaled at the nearest month both share;
     * a series that shares no month with the result is ignored.
     */
    static NavigableMap<YearMonth, BigDecimal> chain(List<NavigableMap<YearMonth, BigDecimal>> series) {
        NavigableMap<YearMonth, BigDecimal> result = new TreeMap<>();
        for (NavigableMap<YearMonth, BigDecimal> s : series) {
            if (s.isEmpty()) {
                continue;
            }
            if (result.isEmpty()) {
                result.putAll(s);
                continue;
            }
            YearMonth first = result.firstKey();
            YearMonth last = result.lastKey();
            YearMonth earliestShared = null;
            YearMonth latestShared = null;
            for (YearMonth m : s.subMap(first, true, last, true).keySet()) {
                if (result.containsKey(m)) {
                    if (earliestShared == null) {
                        earliestShared = m;
                    }
                    latestShared = m;
                }
            }
            if (earliestShared == null) {
                continue;
            }
            BigDecimal back = result.get(earliestShared).divide(s.get(earliestShared), MC);
            for (Map.Entry<YearMonth, BigDecimal> e : s.headMap(first, false).entrySet()) {
                result.put(e.getKey(), e.getValue().multiply(back, MC));
            }
            BigDecimal forward = result.get(latestShared).divide(s.get(latestShared), MC);
            for (Map.Entry<YearMonth, BigDecimal> e : s.tailMap(last, false).entrySet()) {
                result.put(e.getKey(), e.getValue().multiply(forward, MC));
            }
        }
        return result;
    }
}
