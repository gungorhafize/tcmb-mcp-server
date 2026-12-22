package dev.tcmbmcp.inflation;

import java.math.BigDecimal;
import java.math.MathContext;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Consumer prices from TCMB's public "Tüketici Fiyatları" page, which needs no API key. The page has a
 * table with one row per month: {@code 11-2026 | 30.08 | 1.11} (month, annual % change, monthly % change).
 *
 * <p>The page publishes rates, not an index, so the index is rebuilt by compounding the monthly changes
 * from 100 in the month before the first row. The rates are rounded to two decimals, so over many years
 * the rebuilt index can drift a little from TURKSTAT's own; the published annual and monthly rates
 * themselves are returned unchanged.
 */
@Component
public class TcmbPageCpiSource implements CpiSource {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MIN_ROWS = 12;

    private static final Pattern ROW = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CELL = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern MONTH = Pattern.compile("(\\d{1,2})-(\\d{4})");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:[.,]\\d+)?");

    private final RestClient http;
    private final CpiPageProperties props;

    public TcmbPageCpiSource(RestClient.Builder builder, CpiPageProperties props) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(props.connectTimeout());
        requestFactory.setReadTimeout(props.readTimeout());
        this.http = builder
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, "tcmb-mcp-server")
                .build();
        this.props = props;
    }

    @Override
    public CpiData load() {
        String html;
        try {
            html = download();
        } catch (ResourceAccessException e) {
            html = download(); // one retry on a network error, like the other clients
        }
        return parse(html);
    }

    private String download() {
        try {
            byte[] body = http.get().uri(URI.create(props.url())).retrieve().body(byte[].class);
            return body == null ? "" : new String(body, StandardCharsets.UTF_8);
        } catch (ResourceAccessException e) {
            throw e;
        } catch (RestClientException e) {
            throw new IllegalStateException("Could not read TCMB's consumer prices page: " + e.getMessage(), e);
        }
    }

    record Row(YearMonth month, BigDecimal annual, BigDecimal monthly) {
    }

    static CpiData parse(String html) {
        List<Row> rows = rows(html);
        if (rows.size() < MIN_ROWS) {
            throw new IllegalStateException("TCMB's consumer prices page has no inflation table (found " + rows.size()
                    + " rows). The page layout may have changed.");
        }
        Map<YearMonth, BigDecimal> annual = new HashMap<>();
        Map<YearMonth, BigDecimal> monthly = new HashMap<>();
        for (Row r : rows) {
            annual.put(r.month(), r.annual());
            monthly.put(r.month(), r.monthly());
        }
        // compound the newest unbroken run of months
        NavigableMap<YearMonth, BigDecimal> byMonth = new TreeMap<>(monthly);
        YearMonth first = byMonth.lastKey();
        while (byMonth.containsKey(first.minusMonths(1))) {
            first = first.minusMonths(1);
        }
        NavigableMap<YearMonth, BigDecimal> index = new TreeMap<>();
        BigDecimal level = HUNDRED;
        index.put(first.minusMonths(1), level);
        for (Map.Entry<YearMonth, BigDecimal> e : byMonth.tailMap(first, true).entrySet()) {
            level = level.multiply(BigDecimal.ONE.add(e.getValue().divide(HUNDRED, MC)), MC);
            index.put(e.getKey(), level);
        }
        String source = "TCMB consumer prices page (published annual and monthly CPI changes; index rebuilt by "
                + "compounding the monthly changes from " + first.minusMonths(1) + "=100)";
        return new CpiData(source, index, monthly, annual);
    }

    static List<Row> rows(String html) {
        List<Row> out = new ArrayList<>();
        Matcher row = ROW.matcher(html);
        while (row.find()) {
            List<String> cells = new ArrayList<>();
            Matcher cell = CELL.matcher(row.group(1));
            while (cell.find()) {
                cells.add(TAG.matcher(cell.group(1)).replaceAll("").replace("&nbsp;", " ").trim());
            }
            if (cells.size() < 3) {
                continue;
            }
            Matcher m = MONTH.matcher(cells.get(0));
            if (!m.matches() || !NUMBER.matcher(cells.get(1)).matches() || !NUMBER.matcher(cells.get(2)).matches()) {
                continue; // header or another table
            }
            int month = Integer.parseInt(m.group(1));
            if (month < 1 || month > 12) {
                continue;
            }
            out.add(new Row(YearMonth.of(Integer.parseInt(m.group(2)), month), number(cells.get(1)), number(cells.get(2))));
        }
        return out;
    }

    private static BigDecimal number(String s) {
        return new BigDecimal(s.replace(',', '.'));
    }
}
