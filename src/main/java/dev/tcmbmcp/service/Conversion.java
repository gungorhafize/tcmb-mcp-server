package dev.tcmbmcp.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.tcmbmcp.model.RateType;

/** Result of converting {@code amount} of {@code from} into {@code to}. */
public record Conversion(
        BigDecimal amount,
        String from,
        String to,
        BigDecimal result,
        BigDecimal rate,
        RateType rateType,
        LocalDate bulletinDate,
        String bulletinNo) {
}
