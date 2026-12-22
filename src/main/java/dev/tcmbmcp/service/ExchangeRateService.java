package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import dev.tcmbmcp.TcmbProperties;
import dev.tcmbmcp.client.TcmbClient;
import dev.tcmbmcp.client.TcmbClientException;
import dev.tcmbmcp.model.CurrencyRate;
import dev.tcmbmcp.model.RateBulletin;
import dev.tcmbmcp.model.RateType;

/**
 * Looks up, converts and summarises TCMB rates.
 *
 * <p>Past bulletins never change, so they are cached for the life of the process (bounded).
 * The latest bulletin is cached for {@link TcmbProperties#latestCacheTtl()}.
 */
@Service
public class ExchangeRateService {

    public static final String TRY = "TRY";

    private static final int MAX_CACHED_DAYS = 1_000;
    private static final MathContext MC = MathContext.DECIMAL64;

    private final TcmbClient client;
    private final TcmbProperties props;
    private final Clock clock;

    private final Map<LocalDate, Optional<RateBulletin>> byDate = new ConcurrentHashMap<>();
    private volatile CachedLatest latest;

    private record CachedLatest(RateBulletin bulletin, Instant fetchedAt) {
    }

    public ExchangeRateService(TcmbClient client, TcmbProperties props, Clock clock) {
        this.client = client;
        this.props = props;
        this.clock = clock;
    }

    /** The most recent bulletin. */
    public RateBulletin latest() {
        CachedLatest cached = latest;
        if (cached != null && cached.fetchedAt().plus(props.latestCacheTtl()).isAfter(clock.instant())) {
            return cached.bulletin();
        }
        RateBulletin fresh = client.fetchLatest();
        latest = new CachedLatest(fresh, clock.instant());
        return fresh;
    }

    /**
     * The bulletin in effect on {@code date}: that day's, or the closest earlier one when TCMB
     * published none (weekend, holiday). A null date means the latest bulletin.
     */
    public RateBulletin bulletinFor(LocalDate date) {
        if (date == null) {
            return latest();
        }
        if (date.isAfter(today())) {
            throw new IllegalArgumentException("Date " + date + " is in the future. TCMB only publishes past rates.");
        }
        for (int back = 0; back <= props.maxLookbackDays(); back++) {
            Optional<RateBulletin> bulletin = exact(date.minusDays(back));
            if (bulletin.isPresent()) {
                return bulletin.get();
            }
        }
        throw new TcmbClientException("TCMB published no bulletin in the " + props.maxLookbackDays()
                + " days up to " + date + ".");
    }

    public RateQuote quote(String currency, LocalDate date) {
        RateBulletin bulletin = bulletinFor(date);
        CurrencyRate r = find(bulletin, normalize(currency));
        return new RateQuote(r.code(), r.nameTr(), r.nameEn(), r.unit(),
                r.forexBuying(), r.forexSelling(), r.banknoteBuying(), r.banknoteSelling(),
                bulletin.date(), bulletin.bulletinNo(), date == null ? bulletin.date() : date);
    }

    public Conversion convert(BigDecimal amount, String from, String to, LocalDate date, RateType type) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Amount must be zero or positive.");
        }
        String f = normalize(from);
        String t = normalize(to);
        RateBulletin bulletin = bulletinFor(date);

        // Everything goes through TRY: rate(from -> to) = TRY per 1 `from` / TRY per 1 `to`.
        BigDecimal rate = liraPerOne(bulletin, f, type).divide(liraPerOne(bulletin, t, type), MC);
        return new Conversion(amount, f, t,
                amount.multiply(rate, MC).setScale(4, RoundingMode.HALF_UP),
                rate.setScale(6, RoundingMode.HALF_UP),
                type, bulletin.date(), bulletin.bulletinNo());
    }

    public RateHistory history(String currency, LocalDate start, LocalDate end, RateType type) {
        String code = normalize(currency);
        if (code.equals(TRY)) {
            throw new IllegalArgumentException("TRY is the base currency; pick a foreign currency such as USD or EUR.");
        }
        if (start == null || end == null) {
            throw new IllegalArgumentException("Both startDate and endDate are required.");
        }
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("startDate " + start + " is after endDate " + end + ".");
        }
        if (end.isAfter(today())) {
            throw new IllegalArgumentException("endDate " + end + " is in the future.");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > props.maxHistoryDays()) {
            throw new IllegalArgumentException("Range is " + days + " days; the maximum is "
                    + props.maxHistoryDays() + ". Split it into smaller ranges.");
        }

        List<RateHistory.Point> points = new ArrayList<>();
        int unit = 1;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            Optional<RateBulletin> bulletin = exact(d);
            if (bulletin.isEmpty()) {
                continue;
            }
            CurrencyRate r = find(bulletin.get(), code);
            BigDecimal price = r.price(type);
            if (price != null) {
                unit = r.unit();
                points.add(new RateHistory.Point(bulletin.get().date(), price));
            }
        }
        if (points.isEmpty()) {
            throw new IllegalArgumentException("TCMB published no " + type + " rate for " + code
                    + " between " + start + " and " + end + ".");
        }
        return new RateHistory(code, unit, type, start, end, points, summarize(points));
    }

    private static RateHistory.Summary summarize(List<RateHistory.Point> points) {
        RateHistory.Point first = points.get(0);
        RateHistory.Point last = points.get(points.size() - 1);
        Comparator<RateHistory.Point> byPrice = Comparator.comparing(RateHistory.Point::price);
        BigDecimal change = last.price().subtract(first.price())
                .multiply(BigDecimal.valueOf(100))
                .divide(first.price(), 2, RoundingMode.HALF_UP);
        return new RateHistory.Summary(points.size(), first, last,
                points.stream().min(byPrice).orElseThrow(),
                points.stream().max(byPrice).orElseThrow(),
                change);
    }

    /** The bulletin published exactly on {@code date}, cached. Weekends are skipped without a request. */
    private Optional<RateBulletin> exact(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return Optional.empty();
        }
        Optional<RateBulletin> cached = byDate.get(date);
        if (cached != null) {
            return cached;
        }
        Optional<RateBulletin> fetched = client.fetchForDate(date);
        // Today's bulletin appears in the afternoon: don't remember that it was missing.
        if (fetched.isPresent() || date.isBefore(today())) {
            if (byDate.size() >= MAX_CACHED_DAYS) {
                byDate.clear();
            }
            byDate.put(date, fetched);
        }
        return fetched;
    }

    private static BigDecimal liraPerOne(RateBulletin bulletin, String code, RateType type) {
        if (code.equals(TRY)) {
            return BigDecimal.ONE;
        }
        CurrencyRate r = find(bulletin, code);
        BigDecimal price = r.price(type);
        if (price == null) {
            throw new IllegalArgumentException("TCMB publishes no " + type + " rate for " + code
                    + ". Try rateType FOREX_BUYING.");
        }
        return price.divide(BigDecimal.valueOf(r.unit()), MC);
    }

    private static CurrencyRate find(RateBulletin bulletin, String code) {
        return bulletin.rate(code).orElseThrow(() -> new IllegalArgumentException(
                "TCMB does not publish a rate for '" + code + "'. Available: "
                        + String.join(", ", bulletin.rates().keySet()) + " (and TRY)."));
    }

    private static String normalize(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Currency code is required, e.g. USD.");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
