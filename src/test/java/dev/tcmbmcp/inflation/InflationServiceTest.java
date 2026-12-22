package dev.tcmbmcp.inflation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.tcmbmcp.evds.EvdsClient;
import dev.tcmbmcp.evds.EvdsException;
import dev.tcmbmcp.evds.EvdsProperties;
import dev.tcmbmcp.evds.EvdsQuery;
import dev.tcmbmcp.evds.Observation;

class InflationServiceTest {

    private static final String NEW = "TP.TUKFIY2025.GENEL";
    private static final String OLD = "TP.FG.J0";
    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    /** Serves monthly series from memory and counts requests. */
    static final class FakeEvds implements EvdsClient {
        final Map<String, NavigableMap<YearMonth, String>> series = new HashMap<>();
        final List<String> requests = new ArrayList<>();

        void put(String code, YearMonth first, String... values) {
            NavigableMap<YearMonth, String> m = series.computeIfAbsent(code, c -> new TreeMap<>());
            for (int i = 0; i < values.length; i++) {
                m.put(first.plusMonths(i), values[i]);
            }
        }

        @Override
        public List<Observation> fetch(EvdsQuery q) {
            requests.add(q.seriesCode());
            List<Observation> out = new ArrayList<>();
            series.getOrDefault(q.seriesCode(), new TreeMap<>()).forEach((m, v) -> out.add(
                    new Observation(m.getYear() + "-" + m.getMonthValue(), m.atDay(1), new BigDecimal(v))));
            return out;
        }
    }

    static final class MutableClock extends Clock {
        Instant now = LocalDate.of(2025, 7, 10).atStartOfDay(ISTANBUL).toInstant();

        @Override
        public ZoneId getZone() {
            return ISTANBUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final FakeEvds evds = new FakeEvds();
    private final MutableClock clock = new MutableClock();
    private InflationService service;

    @BeforeEach
    void setUp() {
        // new base: 2025-01..2025-06; old base: 2024-01..2025-03, linked at 2025-01 (2000 -> 100, factor 0.05)
        evds.put(NEW, YearMonth.of(2025, 1), "100", "102", "104", "106", "108", "110");
        evds.put(OLD, YearMonth.of(2024, 1),
                "1500", "1540", "1580", "1620", "1660", "1700", "1740", "1780", "1820", "1860", "1900", "1950",
                "2000", "2040", "2080");
        EvdsProperties props = new EvdsProperties("http://unused", "key", Duration.ofSeconds(1),
                Duration.ofSeconds(1), Duration.ofHours(6), List.of(NEW, OLD), 24);
        evdsSource = new EvdsCpiSource(evds, props, clock);
        service = serviceWith(new InflationService.NamedSource("EVDS", evdsSource));
    }

    private EvdsCpiSource evdsSource;

    private InflationService serviceWith(InflationService.NamedSource... sources) {
        return new InflationService(List.of(sources), Duration.ofHours(6), 24, clock);
    }

    @Test
    void chainsTheOldSeriesOntoTheNewBase() {
        NavigableMap<YearMonth, BigDecimal> index = service.index();

        assertThat(index.firstKey()).isEqualTo(YearMonth.of(2024, 1));
        assertThat(index.lastKey()).isEqualTo(YearMonth.of(2025, 6));
        assertThat(index.get(YearMonth.of(2024, 1))).isEqualByComparingTo("75");      // 1500 * 0.05
        assertThat(index.get(YearMonth.of(2025, 2))).isEqualByComparingTo("102");     // the new series wins
    }

    @Test
    void chainFillsNewerMonthsFromAnotherSeriesToo() {
        NavigableMap<YearMonth, BigDecimal> a = new TreeMap<>(Map.of(YearMonth.of(2025, 1), new BigDecimal("100")));
        NavigableMap<YearMonth, BigDecimal> b = new TreeMap<>(Map.of(
                YearMonth.of(2025, 1), new BigDecimal("50"), YearMonth.of(2025, 2), new BigDecimal("55")));

        assertThat(EvdsCpiSource.chain(List.of(a, b)).get(YearMonth.of(2025, 2))).isEqualByComparingTo("110");
    }

    @Test
    void chainIgnoresASeriesWithNoSharedMonth() {
        NavigableMap<YearMonth, BigDecimal> a = new TreeMap<>(Map.of(YearMonth.of(2025, 1), BigDecimal.ONE));
        NavigableMap<YearMonth, BigDecimal> b = new TreeMap<>(Map.of(YearMonth.of(2020, 1), BigDecimal.TEN));

        assertThat(EvdsCpiSource.chain(List.of(a, b))).containsOnlyKeys(YearMonth.of(2025, 1));
    }

    @Test
    void reportsMonthlyAndAnnualChangesAcrossTheBaseChange() {
        InflationReport r = service.inflation(YearMonth.of(2025, 1), YearMonth.of(2025, 3));

        assertThat(r.source()).contains(NEW).contains("chained from " + OLD);
        assertThat(r.note()).isNull();
        assertThat(r.latestPublishedMonth()).isEqualTo("2025-06");
        assertThat(r.months()).extracting(InflationPoint::month).containsExactly("2025-01", "2025-02", "2025-03");
        InflationPoint jan = r.months().get(0);
        assertThat(jan.monthlyChangePercent()).isEqualByComparingTo("2.56");  // 100 / 97.5 (old 1950 * 0.05)
        assertThat(jan.annualChangePercent()).isEqualByComparingTo("33.33");  // 100 / 75
        assertThat(r.months().get(1).monthlyChangePercent()).isEqualByComparingTo("2.00");
        assertThat(r.rangeChangePercent()).isEqualByComparingTo("6.67");      // 104 / 97.5
    }

    @Test
    void defaultsToTheLatestTwelveMonths() {
        InflationReport r = service.inflation(null, null);

        assertThat(r.startMonth()).isEqualTo("2024-07");
        assertThat(r.endMonth()).isEqualTo("2025-06");
        assertThat(r.months()).hasSize(12);
    }

    @Test
    void adjustsAnAmountForInflation() {
        AdjustedValue v = service.adjust(new BigDecimal("1000"), YearMonth.of(2024, 1), null);

        assertThat(v.toMonth()).isEqualTo("2025-06");
        assertThat(v.adjustedAmount()).isEqualByComparingTo("1466.67");        // 1000 * 110 / 75
        assertThat(v.cumulativeInflationPercent()).isEqualByComparingTo("46.67");
        assertThat(v.months()).isEqualTo(17);
        assertThat(v.averageAnnualInflationPercent()).isEqualByComparingTo("31.04");
    }

    @Test
    void leavesTheAnnualRateOutForLessThanAYear() {
        AdjustedValue v = service.adjust(new BigDecimal("100"), YearMonth.of(2025, 1), YearMonth.of(2025, 6));

        assertThat(v.adjustedAmount()).isEqualByComparingTo("110.00");
        assertThat(v.averageAnnualInflationPercent()).isNull();
    }

    @Test
    void namesTheLatestMonthWhenAskedForAnUnpublishedOne() {
        assertThatThrownBy(() -> service.adjust(BigDecimal.ONE, YearMonth.of(2024, 1), YearMonth.of(2025, 7)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2025-07 is not published yet").hasMessageContaining("2025-06");
    }

    @Test
    void namesTheCoveredRangeForMonthsBeforeTheData() {
        assertThatThrownBy(() -> service.inflation(YearMonth.of(2023, 1), YearMonth.of(2024, 3)))
                .hasMessageContaining("covers 2024-01 to 2025-06");
    }

    @Test
    void rejectsBadRanges() {
        assertThatThrownBy(() -> service.inflation(YearMonth.of(2025, 3), YearMonth.of(2025, 1)))
                .hasMessageContaining("is after");
        assertThatThrownBy(() -> service.adjust(new BigDecimal("-1"), YearMonth.of(2025, 1), null))
                .hasMessageContaining("zero or more");
    }

    @Test
    void downloadsOncePerCachePeriod() {
        service.inflation(null, null);
        service.adjust(BigDecimal.ONE, YearMonth.of(2025, 1), null);
        assertThat(evds.requests).containsExactly(NEW, OLD);

        clock.now = clock.now.plus(Duration.ofHours(7));
        service.inflation(null, null);
        assertThat(evds.requests).hasSize(4);
    }

    @Test
    void failsClearlyWhenEvdsHasNoCpi() {
        evds.series.clear();

        assertThatThrownBy(() -> service.inflation(null, null))
                .isInstanceOf(EvdsException.class).hasMessageContaining("no CPI data");
    }

    @Test
    void fallsBackToTheNextSourceAndSaysWhy() {
        CpiSource broken = () -> {
            throw new EvdsException("EVDS refused the API key (HTTP 401). Check EVDS_API_KEY.");
        };
        InflationService withFallback = serviceWith(new InflationService.NamedSource("EVDS", broken),
                new InflationService.NamedSource("TCMB page", evdsSource));

        InflationReport r = withFallback.inflation(null, null);

        assertThat(r.months()).hasSize(12);
        assertThat(r.note()).isEqualTo("EVDS failed: EVDS refused the API key (HTTP 401). Check EVDS_API_KEY. "
                + "Used TCMB page instead.");
    }

    @Test
    void reportsEveryFailureWhenNoSourceAnswers() {
        CpiSource a = () -> {
            throw new EvdsException("no key");
        };
        CpiSource b = () -> {
            throw new IllegalStateException("page changed");
        };

        assertThatThrownBy(() -> serviceWith(new InflationService.NamedSource("EVDS", a),
                new InflationService.NamedSource("page", b)).inflation(null, null))
                .hasMessageContaining("EVDS failed: no key").hasMessageContaining("page failed: page changed");
    }

    @Test
    void prefersPublishedRatesOverComputedOnes() {
        NavigableMap<YearMonth, BigDecimal> index = new TreeMap<>(Map.of(
                YearMonth.of(2025, 1), new BigDecimal("100"), YearMonth.of(2025, 2), new BigDecimal("101.27")));
        CpiSource page = () -> new CpiData("page", index,
                Map.of(YearMonth.of(2025, 2), new BigDecimal("1.27")), Map.of(YearMonth.of(2025, 2), new BigDecimal("30.08")));

        InflationPoint feb = serviceWith(new InflationService.NamedSource("page", page))
                .inflation(YearMonth.of(2025, 2), YearMonth.of(2025, 2)).months().get(0);

        assertThat(feb.monthlyChangePercent()).isEqualByComparingTo("1.27");
        assertThat(feb.annualChangePercent()).isEqualByComparingTo("30.08"); // no index a year back, yet known
    }
}
