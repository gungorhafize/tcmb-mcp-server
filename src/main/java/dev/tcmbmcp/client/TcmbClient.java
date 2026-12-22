package dev.tcmbmcp.client;

import java.time.LocalDate;
import java.util.Optional;

import dev.tcmbmcp.model.RateBulletin;

/** Reads exchange rate bulletins from TCMB. */
public interface TcmbClient {

    /** The most recently published bulletin. */
    RateBulletin fetchLatest();

    /**
     * The bulletin published on {@code date}, or empty when TCMB published none that day
     * (weekends, public holidays).
     */
    Optional<RateBulletin> fetchForDate(LocalDate date);
}
