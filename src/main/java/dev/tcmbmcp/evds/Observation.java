package dev.tcmbmcp.evds;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One value of an EVDS series.
 *
 * @param period the period exactly as EVDS labels it, e.g. "2025-3" (monthly) or "21-12-2026" (daily)
 * @param date   first day of that period, or null when the label has an unknown form
 * @param value  the value, or null when EVDS has none for the period
 */
public record Observation(String period, LocalDate date, BigDecimal value) {
}
