package dev.tcmbmcp.evds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class EvdsJsonParserTest {

    private final EvdsJsonParser parser = new EvdsJsonParser();

    static byte[] fixture(String name) {
        try (InputStream in = EvdsJsonParserTest.class.getResourceAsStream("/fixtures/" + name)) {
            return in.readAllBytes();
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("missing fixture " + name, e);
        }
    }

    private static byte[] json(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void readsMonthlySeriesInTheShapeEvdsSends() {
        List<Observation> obs = parser.parse(fixture("evds-monthly-two-series.json"), "TP.FG.J0");

        assertThat(obs).hasSize(6);
        assertThat(obs.get(0)).isEqualTo(new Observation("2020-1", LocalDate.of(2020, 1, 1), new BigDecimal("446.45")));
        assertThat(obs.get(obs.size() - 1).date()).isEqualTo(LocalDate.of(2020, 6, 1));
    }

    @Test
    void picksTheColumnOfTheRequestedSeries() {
        List<Observation> obs = parser.parse(fixture("evds-monthly-two-series.json"), "TP.APIFON4");

        assertThat(obs.get(2).value()).isEqualByComparingTo("9.27");
    }

    @Test
    void readsTheColumnEvdsRenamesWhenAFormulaIsApplied() {
        byte[] body = json("""
                {"items": [{"Tarih": "2025-12", "TP_TUKFIY2025_GENEL-3": "31.07000000"}]}""");

        assertThat(parser.parse(body, "TP.TUKFIY2025.GENEL").get(0).value()).isEqualByComparingTo("31.07");
    }

    @Test
    void missingEmptyAndNullValuesBecomeNull() {
        byte[] body = json("""
                {"items": [
                  {"Tarih": "2025-1", "TP_X": ""},
                  {"Tarih": "2025-2", "TP_X": null},
                  {"Tarih": "2025-3"}
                ]}""");

        assertThat(parser.parse(body, "TP.X")).extracting(Observation::value).containsOnlyNulls();
    }

    @Test
    void understandsDailyQuarterlyAndYearlyLabels() {
        byte[] body = json("""
                {"items": [
                  {"Tarih": "21-12-2026", "TP_X": "1"},
                  {"Tarih": "2026-Q3", "TP_X": "1"},
                  {"Tarih": "2026", "TP_X": "1"}
                ]}""");

        assertThat(parser.parse(body, "TP.X")).extracting(Observation::date).containsExactly(
                LocalDate.of(2026, 12, 21), LocalDate.of(2026, 7, 1), LocalDate.of(2026, 1, 1));
    }

    @Test
    void fallsBackToUnixTimeInIstanbulForUnknownLabels() {
        byte[] body = json("""
                {"items": [{"Tarih": "2020 hafta 1", "TP_X": "1", "UNIXTIME": {"$numberLong": "1577833200"}}]}""");

        assertThat(parser.parse(body, "TP.X").get(0).date()).isEqualTo(LocalDate.of(2020, 1, 1));
    }

    @Test
    void rejectsAnswersThatAreNotEvdsJson() {
        assertThatThrownBy(() -> parser.parse(json("<html>login</html>"), "TP.X"))
                .isInstanceOf(EvdsException.class).hasMessageContaining("not JSON");
        assertThatThrownBy(() -> parser.parse(json("{\"status\":\"403\"}"), "TP.X"))
                .isInstanceOf(EvdsException.class).hasMessageContaining("no 'items'");
    }
}
