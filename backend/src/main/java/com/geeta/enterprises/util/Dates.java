package com.geeta.enterprises.util;

import com.google.cloud.Timestamp;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

public final class Dates {

    public static final String DATE_PATTERN = "^\\d{4}-\\d{2}-\\d{2}$";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

    private Dates() {
    }

    public static ZoneId zone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (Exception exception) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    public static String todayKey(ZoneId zone) {
        return LocalDate.now(zone).format(DATE_FORMAT);
    }

    public static String dateKey(Timestamp timestamp, ZoneId zone) {
        if (timestamp == null) {
            return "";
        }
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos()).atZone(zone).toLocalDate().format(DATE_FORMAT);
    }

    public static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value, DATE_FORMAT);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    public static Timestamp startOfDay(String date, ZoneId zone) {
        LocalDate localDate = parseDate(date);
        if (localDate == null) {
            return null;
        }
        return Timestamp.of(java.util.Date.from(localDate.atStartOfDay(zone).toInstant()));
    }

    public static Timestamp endOfDay(String date, ZoneId zone) {
        LocalDate localDate = parseDate(date);
        if (localDate == null) {
            return null;
        }
        LocalDateTime end = LocalDateTime.of(localDate, LocalTime.MAX);
        return Timestamp.of(java.util.Date.from(end.atZone(zone).toInstant()));
    }

    public static Timestamp billTimestamp(String billDate, ZoneId zone) {
        LocalDate localDate = parseDate(billDate);
        if (localDate == null) {
            return Timestamp.now();
        }
        return Timestamp.of(java.util.Date.from(localDate.atStartOfDay(zone).toInstant()));
    }
}
