package dev.tcmbmcp.evds;

import java.net.URI;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls the EVDS web service. Parameters go in the path, joined with '&amp;' and without '?':
 * {@code /series=CODE&startDate=dd-MM-yyyy&endDate=dd-MM-yyyy&type=json}. The API key travels in the
 * {@code key} header, never in the URL. A network error is retried once.
 */
@Component
public class HttpEvdsClient implements EvdsClient {

    private static final DateTimeFormatter EVDS_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final int ATTEMPTS = 2;

    private final RestClient http;
    private final EvdsProperties props;
    private final EvdsJsonParser parser;

    public HttpEvdsClient(RestClient.Builder builder, EvdsProperties props, EvdsJsonParser parser) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(props.connectTimeout());
        requestFactory.setReadTimeout(props.readTimeout());
        this.http = builder
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, "tcmb-mcp-server")
                .build();
        this.props = props;
        this.parser = parser;
    }

    @Override
    public List<Observation> fetch(EvdsQuery query) {
        if (!props.hasApiKey()) {
            throw new EvdsException("EVDS_API_KEY is not set. EVDS needs a free personal API key: sign up at "
                    + "https://evds3.tcmb.gov.tr, open your profile, copy the API key and pass it to this "
                    + "server as the EVDS_API_KEY environment variable.");
        }
        URI uri = URI.create(stripSlash(props.baseUrl()) + path(query));
        for (int attempt = 1; ; attempt++) {
            try {
                return fetchOnce(uri, query.seriesCode());
            } catch (ResourceAccessException e) {
                if (attempt >= ATTEMPTS) {
                    throw new EvdsException("Could not reach EVDS after " + ATTEMPTS + " attempts: "
                            + e.getMessage(), e);
                }
            }
        }
    }

    static String path(EvdsQuery q) {
        StringBuilder p = new StringBuilder("/series=").append(q.seriesCode())
                .append("&startDate=").append(EVDS_DATE.format(q.start()))
                .append("&endDate=").append(EVDS_DATE.format(q.end()))
                .append("&type=json");
        if (q.formula() != null) {
            p.append("&formulas=").append(q.formula().code());
        }
        if (q.frequency() != null) {
            p.append("&frequency=").append(q.frequency().code());
        }
        return p.toString();
    }

    private List<Observation> fetchOnce(URI uri, String seriesCode) {
        try {
            byte[] body = http.get().uri(uri).header("key", props.apiKey().trim()).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status == HttpStatus.FORBIDDEN.value() || status == HttpStatus.UNAUTHORIZED.value()) {
                    throw new EvdsException("EVDS refused the API key (HTTP " + status + "). Check EVDS_API_KEY.");
                }
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new EvdsException("EVDS answered HTTP " + status + " for series " + seriesCode);
                }
                MediaType type = response.getHeaders().getContentType();
                if (type != null && !type.getSubtype().contains("json")) {
                    throw new EvdsException("EVDS answered " + type + " instead of JSON for series " + seriesCode
                            + ". Check the series code.");
                }
                return response.getBody().readAllBytes();
            });
            return parser.parse(body, seriesCode);
        } catch (ResourceAccessException e) {
            throw e;
        } catch (RestClientException e) {
            throw new EvdsException("Could not read EVDS's answer: " + e.getMessage(), e);
        }
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
