package com.geeta.enterprises.util;

import com.google.cloud.Timestamp;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Numbers {

    private Numbers() {
    }

    public static double toDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            double result = number.doubleValue();
            return Double.isFinite(result) ? result : fallback;
        }
        if (value == null) {
            return fallback;
        }
        try {
            double result = Double.parseDouble(String.valueOf(value).trim());
            return Double.isFinite(result) ? result : fallback;
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    public static double round2(double value) {
        if (!Double.isFinite(value)) {
            return 0d;
        }
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static int toInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception exception) {
            return fallback;
        }
    }

    public static Timestamp toTimestamp(Object value, Timestamp fallback) {
        if (value instanceof Timestamp timestamp) {
            return timestamp;
        }
        if (value instanceof java.util.Date date) {
            return Timestamp.of(date);
        }
        if (value instanceof Number number) {
            return Timestamp.ofTimeSecondsAndNanos(number.longValue(), 0);
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Timestamp.parseTimestamp(text);
            } catch (Exception ignored) {
                // Not an ISO-8601 timestamp.
            }
        }
        return fallback;
    }
}
