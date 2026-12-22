package dev.tcmbmcp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.tcmbmcp.TcmbProperties;
import dev.tcmbmcp.model.RateType;
import dev.tcmbmcp.tool.ExchangeRateTools;

class ExchangeRateServiceTest {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    // Tuesday 22 December 2026, 14:00 in Istanbul
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final LocalDate MON = LocalDate.of(2026, 12, 21);
    private static final LocalDate FRI = LocalDate.of(2026, 12, 18);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 19);
    private static final LocalDate SUN = LocalDate.of(2026, 12, 20);

    private final FakeTcmbClient tcmb = new FakeTcmbClient();
    private MutableClock clock;
    private ExchangeRateService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(ZonedDateTime.of(TODAY.atTime(14, 0), ISTANBUL));
        TcmbProperties props = new TcmbProperties("http://unused", Duration.ofSeconds(1), Duration.ofSeconds(1),
                Duration.ofMinutes(10), 10, 92);
        service = new ExchangeRateService(tcmb, props, clock);
        tcmb.add(FRI, "51.0000", "54.5000");
        tcmb.latest = tcmb.add(MON, "51.3481", "54.9010");
    }

    @Test
    void weekendFallsBackToFridayWithoutRequestingWeekendDays() {
        RateQuote quote = service.quote("usd", SUN);

        assertThat(quote.bulletinDate()).isEqualTo(FRI);
        assertThat(quote.requestedDate()).isEqualTo(SUN);
        assertThat(quote.forexBuying()).isEqualByComparingTo("51.0000");
        assertThat(tcmb.requestedDates).containsExactly(FRI);
    }

    @Test
    void holidayFallsBackToPreviousBusinessDay() {
        LocalDate thursday = LocalDate.of(2026, 12, 17);
        tcmb.add(thursday, "50.9000", "54.4000");
        tcmb.bulletins.remove(FRI); // pretend Friday was a public holiday

        assertThat(service.quote("USD", FRI).bulletinDate()).isEqualTo(thursday);
    }

    @Test
    void allRatesAskOnceForTodaysUnpublishedBulletin() {
        var view = new ExchangeRateTools(service).getExchangeRates(TODAY.toString());

        assertThat(view.bulletinDate()).isEqualTo(MON);
        assertThat(view.rates()).extracting(RateQuote::currency).containsExactly("USD", "EUR", "JPY", "XDR");
        assertThat(view.rates()).allSatisfy(q -> assertThat(q.requestedDate()).isEqualTo(TODAY));
        assertThat(tcmb.requestedDates).containsExactly(TODAY, MON);
    }

    @Test
    void pastDatesAreCached() {
        service.quote("USD", FRI);
        service.quote("EUR", FRI);
        service.convert(BigDecimal.TEN, "USD", "TRY", FRI, RateType.FOREX_BUYING);

        assertThat(tcmb.requestedDates).containsExactly(FRI);
    }

    @Test
    void latestIsCachedUntilTtlExpires() {
        service.latest();
        service.latest();
        assertThat(tcmb.latestCalls).isEqualTo(1);

        clock.advance(Duration.ofMinutes(11));
        service.latest();
        assertThat(tcmb.latestCalls).isEqualTo(2);
    }

    @Test
    void missingTodayIsNotRememberedBecauseItIsPublishedLater() {
        assertThat(service.quote("USD", TODAY).bulletinDate()).isEqualTo(MON);

        tcmb.add(TODAY, "51.5000", "55.0000"); // published at 15:30
        assertThat(service.quote("USD", TODAY).bulletinDate()).isEqualTo(TODAY);
    }

    @Test
    void futureDateIsRejected() {
        assertThatThrownBy(() -> service.quote("USD", TODAY.plusDays(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
    }

    @Test
    void unknownCurrencyListsAvailableOnes() {
        assertThatThrownBy(() -> service.quote("XYZ", MON))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("USD, EUR, JPY, XDR");
    }

    @Test
    void convertsForeignToLira() {
        Conversion c = service.convert(new BigDecimal("100"), "USD", "TRY", MON, RateType.FOREX_BUYING);

        assertThat(c.result()).isEqualByComparingTo("5134.8100");
        assertThat(c.rate()).isEqualByComparingTo("51.3481");
        assertThat(c.bulletinDate()).isEqualTo(MON);
    }

    @Test
    void convertsLiraToForeign() {
        Conversion c = service.convert(new BigDecimal("5134.81"), "TRY", "USD", MON, RateType.FOREX_BUYING);

        assertThat(c.result()).isEqualByComparingTo("100.0000");
    }

    @Test
    void crossRateGoesThroughLira() {
        Conversion c = service.convert(new BigDecimal("100"), "EUR", "USD", MON, RateType.FOREX_BUYING);

        // 54.9010 / 51.3481 = 1.069192...
        assertThat(c.rate()).isEqualByComparingTo("1.069192");
        assertThat(c.result()).isEqualByComparingTo("106.9192");
    }

    @Test
    void respectsUnitForYen() {
        Conversion c = service.convert(new BigDecimal("1000"), "JPY", "TRY", MON, RateType.FOREX_BUYING);

        // JPY is quoted per 100: 1000 JPY = 10 * 31.6926 TRY
        assertThat(c.result()).isEqualByComparingTo("316.9260");
    }

    @Test
    void usesRequestedRateType() {
        Conversion c = service.convert(BigDecimal.ONE, "USD", "TRY", MON, RateType.BANKNOTE_SELLING);

        assertThat(c.result()).isEqualByComparingTo("51.5481");
    }

    @Test
    void unpublishedRateTypeIsExplained() {
        assertThatThrownBy(() -> service.convert(BigDecimal.ONE, "XDR", "TRY", MON, RateType.FOREX_SELLING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no FOREX_SELLING rate for XDR");
    }

    @Test
    void negativeAmountIsRejected() {
        assertThatThrownBy(() -> service.convert(new BigDecimal("-1"), "USD", "TRY", MON, RateType.FOREX_BUYING))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void historySkipsDaysWithoutBulletinAndSummarises() {
        RateHistory h = service.history("USD", FRI, MON, RateType.FOREX_BUYING);

        assertThat(h.points()).extracting(RateHistory.Point::date).containsExactly(FRI, MON);
        assertThat(h.summary().observations()).isEqualTo(2);
        assertThat(h.summary().min().date()).isEqualTo(FRI);
        assertThat(h.summary().max().date()).isEqualTo(MON);
        // (51.3481 - 51.0000) / 51.0000 * 100 = 0.6825...
        assertThat(h.summary().changePercent()).isEqualByComparingTo("0.68");
        assertThat(tcmb.requestedDates).doesNotContain(SAT, SUN);
    }

    @Test
    void historyRangeIsLimited() {
        assertThatThrownBy(() -> service.history("USD", TODAY.minusDays(200), TODAY, RateType.FOREX_BUYING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum is 92");
    }

    @Test
    void historyRejectsReversedRange() {
        assertThatThrownBy(() -> service.history("USD", MON, FRI, RateType.FOREX_BUYING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("after endDate");
    }

    /** A clock tests can move forward. */
    static final class MutableClock extends Clock {
        private ZonedDateTime now;

        MutableClock(ZonedDateTime now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return now.getZone();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(now.withZoneSameInstant(zone));
        }

        @Override
        public java.time.Instant instant() {
            return now.toInstant();
        }
    }
}
