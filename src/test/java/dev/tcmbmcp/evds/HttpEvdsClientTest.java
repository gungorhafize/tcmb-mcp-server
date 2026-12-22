package dev.tcmbmcp.evds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

/** Runs the client against a local server that imitates the EVDS web service. */
class HttpEvdsClientTest {

    private static final String KEY = "test-key-123";

    private HttpServer server;
    private String baseUrl;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String contentType = "application/json;charset=UTF-8";

    @BeforeEach
    void start() throws IOException {
        byte[] body = EvdsJsonParserTest.fixture("evds-monthly-two-series.json");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/igmevdsms-dis", exchange -> {
            requests.add(exchange.getRequestURI().getRawPath() + " query=" + exchange.getRequestURI().getRawQuery()
                    + " key=" + exchange.getRequestHeaders().getFirst("key"));
            boolean authorized = KEY.equals(exchange.getRequestHeaders().getFirst("key"));
            int code = authorized ? status : 403;
            byte[] out = code == 200 ? body : "{\"status\":\"403\"}".getBytes();
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(code, out.length);
            try (OutputStream o = exchange.getResponseBody()) {
                o.write(out);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/igmevdsms-dis";
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpEvdsClient client(String key) {
        EvdsProperties props = new EvdsProperties(baseUrl, key, Duration.ofSeconds(2), Duration.ofSeconds(2),
                Duration.ofHours(6), List.of("TP.FG.J0"), 120);
        return new HttpEvdsClient(RestClient.builder(), props, new EvdsJsonParser());
    }

    private static EvdsQuery query() {
        return new EvdsQuery("TP.FG.J0", LocalDate.of(2020, 1, 1), LocalDate.of(2020, 6, 30),
                EvdsFormula.ANNUAL_PERCENT_CHANGE, EvdsFrequency.MONTHLY);
    }

    @Test
    void sendsParametersInThePathAndTheKeyInAHeader() {
        List<Observation> obs = client(KEY).fetch(query());

        assertThat(obs).hasSize(6);
        assertThat(requests).containsExactly("/igmevdsms-dis/series=TP.FG.J0&startDate=01-01-2020&endDate=30-06-2020"
                + "&type=json&formulas=3&frequency=5 query=null key=" + KEY);
    }

    @Test
    void explainsHowToGetAKeyWithoutCallingEvds() {
        assertThatThrownBy(() -> client(" ").fetch(query()))
                .isInstanceOf(EvdsException.class).hasMessageContaining("EVDS_API_KEY is not set");
        assertThat(requests).isEmpty();
    }

    @Test
    void reportsARefusedKey() {
        assertThatThrownBy(() -> client("wrong").fetch(query()))
                .isInstanceOf(EvdsException.class).hasMessageContaining("refused the API key");
    }

    @Test
    void reportsAnHtmlAnswerAsAProbableBadSeriesCode() {
        contentType = "text/html";

        assertThatThrownBy(() -> client(KEY).fetch(query()))
                .isInstanceOf(EvdsException.class).hasMessageContaining("instead of JSON");
    }

    @Test
    void reportsServerErrors() {
        status = 500;

        assertThatThrownBy(() -> client(KEY).fetch(query()))
                .isInstanceOf(EvdsException.class).hasMessageContaining("HTTP 500");
    }

    @Test
    void refusesSeriesCodesThatCouldChangeTheUrl() {
        assertThatThrownBy(() -> EvdsQuery.level("TP.X&type=xml", LocalDate.now(), LocalDate.now()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not an EVDS series code");
    }
}
