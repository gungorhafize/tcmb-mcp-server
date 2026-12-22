package dev.tcmbmcp.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class EvdsToolsTest {

    @Test
    void parsesTheMonthFormatsPeopleType() {
        YearMonth jan2020 = YearMonth.of(2020, 1);
        assertThat(EvdsTools.parseMonth("2020-01", "m")).isEqualTo(jan2020);
        assertThat(EvdsTools.parseMonth("2020-1", "m")).isEqualTo(jan2020);
        assertThat(EvdsTools.parseMonth(" 2020-01-15 ", "m")).isEqualTo(jan2020);
        assertThat(EvdsTools.parseMonth("01.2020", "m")).isEqualTo(jan2020);
        assertThat(EvdsTools.parseMonth("15.01.2020", "m")).isEqualTo(jan2020);
        assertThat(EvdsTools.parseMonth(" ", "m")).isNull();
    }

    @Test
    void rejectsWhatIsNotAMonth() {
        assertThatThrownBy(() -> EvdsTools.parseMonth("Ocak 2020", "fromMonth"))
                .hasMessageContaining("fromMonth 'Ocak 2020' is not a month");
        assertThatThrownBy(() -> EvdsTools.parseMonth("2020-13", "fromMonth"))
                .hasMessageContaining("no month 13");
    }
}
