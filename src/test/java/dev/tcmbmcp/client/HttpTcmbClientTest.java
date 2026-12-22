package dev.tcmbmcp.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

import dev.tcmbmcp.TcmbProperties;

/** Runs the client against a local HTTP server that imitates TCMB's URL layout. */
class HttpTcmbClientTest {

    private HttpServer server;
    private HttpTcmbClient client;
    private final List<String> paths = new CopyOnWriteArrayList<>();
    private volatile boolean slowOnce;

    @BeforeEach
    void start() throws IOException {
        byte[] bulletin = TcmbXmlParserTest.fixture("tcmb-21122026.xml");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/kurlar", exchange -> {
            String path = exchange.getRequestURI().getPath();
            paths.add(path);
            if (path.equals("/kurlar/202612/18122026.xml") && slowOnce) {
                slowOnce = false;
                sleep(1500); // longer than the read timeout
            }
            int status = switch (path) {
                case "/kurlar/today.xml", "/kurlar/202612/21122026.xml", "/kurlar/202612/18122026.xml" -> 200;
                case "/kurlar/202612/23122026.xml" -> 500;
                default -> 404;
            };
            byte[] body = status == 200 ? bulletin : new byte[0];
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool()); // the retry must not queue behind the slow request
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/kurlar";
        TcmbProperties props = new TcmbProperties(baseUrl, Duration.ofSeconds(2), Duration.ofMillis(500),
                Duration.ofMinutes(10), 10, 92);
        client = new HttpTcmbClient(RestClient.builder(), props, new TcmbXmlParser());
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void fetchesLatest() {
        assertThat(client.fetchLatest().bulletinNo()).isEqualTo("2026/240");
        assertThat(paths).containsExactly("/kurlar/today.xml");
    }

    @Test
    void buildsDatedUrl() {
        assertThat(client.fetchForDate(LocalDate.of(2026, 12, 21))).isPresent();
        assertThat(paths).containsExactly("/kurlar/202612/21122026.xml");
    }

    @Test
    void notFoundMeansNoBulletin() {
        assertThat(client.fetchForDate(LocalDate.of(2026, 12, 19))).isEmpty();
    }

    @Test
    void retriesOnceAfterTimeout() {
        slowOnce = true;

        assertThat(client.fetchForDate(LocalDate.of(2026, 12, 18))).isPresent();
        assertThat(paths).containsExactly("/kurlar/202612/18122026.xml", "/kurlar/202612/18122026.xml");
    }

    @Test
    void serverErrorIsReported() {
        assertThatThrownBy(() -> client.fetchForDate(LocalDate.of(2026, 12, 23)))
                .isInstanceOf(TcmbClientException.class)
                .hasMessageContaining("HTTP 500");
    }
}
