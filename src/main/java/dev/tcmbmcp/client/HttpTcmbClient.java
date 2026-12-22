package dev.tcmbmcp.client;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import dev.tcmbmcp.TcmbProperties;
import dev.tcmbmcp.model.RateBulletin;

/**
 * Reads bulletins over HTTP. TCMB serves the latest one at {@code /today.xml} and past ones at
 * {@code /yyyyMM/ddMMyyyy.xml}; a day without a bulletin answers 404.
 * A network error (timeout, reset connection) is retried once.
 */
@Component
public class HttpTcmbClient implements TcmbClient {

    private static final DateTimeFormatter MONTH_DIR = DateTimeFormatter.ofPattern("yyyyMM");
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("ddMMyyyy");

    private final RestClient http;
    private final TcmbXmlParser parser;

    public HttpTcmbClient(RestClient.Builder builder, TcmbProperties props, TcmbXmlParser parser) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(props.connectTimeout());
        requestFactory.setReadTimeout(props.readTimeout());
        this.http = builder
                .baseUrl(props.baseUrl())
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, "tcmb-mcp-server")
                .build();
        this.parser = parser;
    }

    @Override
    public RateBulletin fetchLatest() {
        return get("/today.xml")
                .orElseThrow(() -> new TcmbClientException("TCMB has no latest bulletin (today.xml returned 404)"));
    }

    @Override
    public Optional<RateBulletin> fetchForDate(LocalDate date) {
        return get("/" + MONTH_DIR.format(date) + "/" + FILE_NAME.format(date) + ".xml");
    }

    private static final int ATTEMPTS = 2;

    private Optional<RateBulletin> get(String path) {
        for (int attempt = 1; ; attempt++) {
            try {
                return getOnce(path);
            } catch (ResourceAccessException e) {
                if (attempt >= ATTEMPTS) {
                    throw new TcmbClientException("Could not reach TCMB after " + ATTEMPTS + " attempts: "
                            + e.getMessage(), e);
                }
            }
        }
    }

    private Optional<RateBulletin> getOnce(String path) {
        try {
            byte[] body = http.get().uri(path).exchange((request, response) -> {
                if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                    return null;
                }
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new TcmbClientException("TCMB answered HTTP " + response.getStatusCode().value() + " for " + path);
                }
                return response.getBody().readAllBytes();
            });
            return Optional.ofNullable(body).map(parser::parse);
        } catch (ResourceAccessException e) {
            throw e;
        } catch (RestClientException e) {
            throw new TcmbClientException("Could not read TCMB's answer: " + e.getMessage(), e);
        }
    }
}
