package dev.tcmbmcp.evds;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns an EVDS JSON answer into observations. The answer looks like
 * <pre>{"totalCount": 2, "items": [{"Tarih": "2020-1", "TP_FG_J0": "446.45000000", "UNIXTIME": {...}}, ...]}</pre>
 * The value's key is the series code with dots replaced by underscores; when a formula is applied
 * EVDS appends "-N" (the formula's number) to it.
 */
@Component
public class EvdsJsonParser {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    private static final Pattern DAY = Pattern.compile("(\\d{1,2})-(\\d{1,2})-(\\d{4})");
    private static final Pattern MONTH = Pattern.compile("(\\d{4})-(\\d{1,2})");
    private static final Pattern QUARTER = Pattern.compile("(\\d{4})-Q([1-4])", Pattern.CASE_INSENSITIVE);
    private static final Pattern SEMESTER = Pattern.compile("(\\d{4})-S([12])", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR = Pattern.compile("\\d{4}");

    public List<Observation> parse(byte[] body, String seriesCode) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException e) {
            throw new EvdsException("EVDS answered something that is not JSON", e);
        }
        JsonNode items = root.path("items");
        if (!items.isArray()) {
            throw new EvdsException("Unexpected EVDS response: no 'items' list");
        }
        String key = seriesCode.replace('.', '_').toUpperCase(Locale.ROOT);
        List<Observation> result = new ArrayList<>(items.size());
        for (JsonNode item : items) {
            String period = item.path("Tarih").asString("");
            result.add(new Observation(period, dateOf(period, item.path("UNIXTIME")), valueOf(item, key)));
        }
        return result;
    }

    private static BigDecimal valueOf(JsonNode item, String key) {
        for (Map.Entry<String, JsonNode> field : item.properties()) {
            String name = field.getKey().toUpperCase(Locale.ROOT);
            if (name.equals(key) || name.startsWith(key + "-")) {
                JsonNode v = field.getValue();
                if (v.isNumber()) {
                    return v.decimalValue();
                }
                String text = v.isNull() ? "" : v.asString("").trim();
                if (text.isEmpty() || text.equalsIgnoreCase("null")) {
                    return null;
                }
                try {
                    return new BigDecimal(text).stripTrailingZeros();
                } catch (NumberFormatException e) {
                    throw new EvdsException("EVDS sent '" + text + "' as a value of " + key);
                }
            }
        }
        return null; // EVDS leaves the field out when a period has no value
    }

    /** First day of the period. The label is preferred; UNIXTIME (midnight Istanbul time) is the fallback. */
    static LocalDate dateOf(String period, JsonNode unixTime) {
        String p = period.trim();
        Matcher m;
        if ((m = DAY.matcher(p)).matches()) {
            return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        }
        if ((m = MONTH.matcher(p)).matches()) {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), 1);
        }
        if ((m = QUARTER.matcher(p)).matches()) {
            return LocalDate.of(Integer.parseInt(m.group(1)), (Integer.parseInt(m.group(2)) - 1) * 3 + 1, 1);
        }
        if ((m = SEMESTER.matcher(p)).matches()) {
            return LocalDate.of(Integer.parseInt(m.group(1)), m.group(2).equals("1") ? 1 : 7, 1);
        }
        if (YEAR.matcher(p).matches()) {
            return LocalDate.of(Integer.parseInt(p), 1, 1);
        }
        JsonNode seconds = unixTime.has("$numberLong") ? unixTime.get("$numberLong") : unixTime;
        try {
            String s = seconds.asString("").trim();
            if (!s.isEmpty()) {
                return LocalDate.ofInstant(Instant.ofEpochSecond(Long.parseLong(s)), ISTANBUL);
            }
        } catch (NumberFormatException ignored) {
            // fall through: the date stays unknown, the period label is still returned
        }
        return null;
    }
}
