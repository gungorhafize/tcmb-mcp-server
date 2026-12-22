package dev.tcmbmcp.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.tcmbmcp.model.CurrencyRate;
import dev.tcmbmcp.model.RateBulletin;

class TcmbXmlParserTest {

    private final TcmbXmlParser parser = new TcmbXmlParser();

    @Test
    void parsesRealBulletin() throws IOException {
        RateBulletin bulletin = parser.parse(fixture("tcmb-21122026.xml"));

        assertThat(bulletin.date()).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(bulletin.bulletinNo()).isEqualTo("2026/240");
        assertThat(bulletin.rates()).hasSize(22);
        assertThat(bulletin.rates().keySet()).startsWith("USD", "AUD", "DKK", "EUR");

        CurrencyRate usd = bulletin.rate("USD").orElseThrow();
        assertThat(usd.nameTr()).isEqualTo("ABD DOLARI");
        assertThat(usd.unit()).isEqualTo(1);
        assertThat(usd.forexBuying()).isEqualByComparingTo("51.3481");
        assertThat(usd.forexSelling()).isEqualByComparingTo("51.4406");
        assertThat(usd.banknoteBuying()).isEqualByComparingTo("51.3122");
        assertThat(usd.banknoteSelling()).isEqualByComparingTo("51.5178");
    }

    @Test
    void keepsUnitAndTrimsNames() throws IOException {
        RateBulletin bulletin = parser.parse(fixture("tcmb-21122026.xml"));

        assertThat(bulletin.rate("JPY").orElseThrow().unit()).isEqualTo(100);
        assertThat(bulletin.rate("XDR").orElseThrow().nameTr()).isEqualTo("ÖZEL ÇEKME HAKKI (SDR)");
    }

    @Test
    void emptyPricesBecomeNull() throws IOException {
        CurrencyRate xdr = parser.parse(fixture("tcmb-21122026.xml")).rate("XDR").orElseThrow();

        assertThat(xdr.forexBuying()).isEqualByComparingTo(new BigDecimal("68.2662"));
        assertThat(xdr.forexSelling()).isNull();
        assertThat(xdr.banknoteBuying()).isNull();
        assertThat(xdr.banknoteSelling()).isNull();
    }

    @Test
    void rejectsDoctypeToPreventXxe() {
        String evil = """
                <?xml version="1.0"?>
                <!DOCTYPE x [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <Tarih_Date Tarih="21.12.2026" Bulten_No="1"><Currency CurrencyCode="USD">
                <Isim>&xxe;</Isim></Currency></Tarih_Date>
                """;

        assertThatThrownBy(() -> parser.parse(evil.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(TcmbClientException.class);
    }

    @Test
    void rejectsUnexpectedDocument() {
        assertThatThrownBy(() -> parser.parse("<html><body>Hata</body></html>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(TcmbClientException.class)
                .hasMessageContaining("root element <html>");
    }

    static byte[] fixture(String name) throws IOException {
        try (InputStream in = TcmbXmlParserTest.class.getResourceAsStream("/fixtures/" + name)) {
            return in.readAllBytes();
        }
    }
}
