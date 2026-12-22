package dev.tcmbmcp.inflation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

class TcmbPageCpiSourceTest {

    static String page() {
        try (InputStream in = TcmbPageCpiSourceTest.class.getResourceAsStream("/fixtures/tcmb-cpi-page.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void readsTheMonthlyTableAndSkipsOtherTables() {
        var rows = TcmbPageCpiSource.rows(page());

        assertThat(rows).hasSize(13);
        assertThat(rows.get(0)).isEqualTo(new TcmbPageCpiSource.Row(YearMonth.of(2026, 11),
                new BigDecimal("30.08"), new BigDecimal("1.11")));
        assertThat(rows.get(12).monthly()).isEqualByComparingTo("-0.10"); // decimal comma accepted
    }

    @Test
    void rebuildsAnIndexByCompoundingMonthlyChanges() {
        CpiData data = TcmbPageCpiSource.parse(page());

        assertThat(data.index().firstKey()).isEqualTo(YearMonth.of(2025, 10));
        assertThat(data.index().get(YearMonth.of(2025, 10))).isEqualByComparingTo("100");
        assertThat(data.index().get(YearMonth.of(2025, 11))).isEqualByComparingTo("99.9");
        assertThat(data.index().get(YearMonth.of(2025, 12))).isEqualByComparingTo("100.899");
        assertThat(data.annualPercent().get(YearMonth.of(2026, 11))).isEqualByComparingTo("30.08");
        assertThat(data.source()).contains("2025-10=100");
    }

    @Test
    void failsClearlyWhenTheTableIsGone() {
        assertThatThrownBy(() -> TcmbPageCpiSource.parse("<html><body>Bakım çalışması</body></html>"))
                .hasMessageContaining("layout may have changed");
    }

    @Test
    void downloadsThePage() throws IOException {
        byte[] body = page().getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tufe", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream o = exchange.getResponseBody()) {
                o.write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/tufe";
            var source = new TcmbPageCpiSource(RestClient.builder(),
                    new CpiPageProperties(url, Duration.ofSeconds(2), Duration.ofSeconds(2)));

            assertThat(source.load().index().lastKey()).isEqualTo(YearMonth.of(2026, 11));
        } finally {
            server.stop(0);
        }
    }
}
