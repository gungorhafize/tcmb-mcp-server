package dev.tcmbmcp.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.tcmbmcp.model.RateType;

class ExchangeRateToolsTest {

    @Test
    void acceptsIsoAndTurkishDates() {
        assertThat(ExchangeRateTools.parseDate("2026-12-21", "date")).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(ExchangeRateTools.parseDate("21.12.2026", "date")).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(ExchangeRateTools.parseDate("  ", "date")).isNull();
        assertThat(ExchangeRateTools.parseDate(null, "date")).isNull();
    }

    @Test
    void explainsBadDate() {
        assertThatThrownBy(() -> ExchangeRateTools.parseDate("dün", "startDate"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("startDate 'dün' is not a date");
    }

    @Test
    void parsesRateTypeLeniently() {
        assertThat(RateType.parse(null)).isEqualTo(RateType.FOREX_BUYING);
        assertThat(RateType.parse("banknote-selling")).isEqualTo(RateType.BANKNOTE_SELLING);
        assertThatThrownBy(() -> RateType.parse("mid"))
                .hasMessageContaining("FOREX_BUYING, FOREX_SELLING");
    }
}
