package com.geeta.enterprises.util;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Maps {

    private Maps() {
    }

    public static Map<String, Object> document(DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists()) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> raw = snapshot.getData();
        if (raw != null) {
            data.putAll(raw);
        }
        data.put("id", snapshot.getId());
        return data;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        if (value instanceof Map<?, ?> input) {
            return (Map<String, Object>) input;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> mapList(Object value) {
        if (!(value instanceof List<?> input)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : input) {
            if (item instanceof Map<?, ?>) {
                result.add((Map<String, Object>) item);
            }
        }
        return result;
    }

    public static String string(Map<String, Object> source, String key) {
        return Text.clean(source.get(key));
    }

    public static String string(Map<String, Object> source, String key, String fallback) {
        String value = string(source, key);
        return value.isBlank() ? fallback : value;
    }

    public static double number(Map<String, Object> source, String key) {
        return Numbers.toDouble(source.get(key), 0d);
    }

    public static double number(Map<String, Object> source, String key, double fallback) {
        return Numbers.toDouble(source.get(key), fallback);
    }

    public static boolean bool(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value instanceof Boolean bool) {
            return bool;
        }
        return "true".equalsIgnoreCase(String.valueOf(value));
    }

    public static Timestamp timestamp(Map<String, Object> source, String key) {
        return Numbers.toTimestamp(source.get(key), null);
    }

    /**
     * Recursively converts Firestore Timestamp values into ISO-8601 strings so
     * they can be serialized by Jackson without exposing SDK internals.
     */
    public static Object sanitize(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toDate().toInstant().toString();
        }
        if (value instanceof java.util.Date date) {
            return date.toInstant().toString();
        }
        if (value instanceof Map<?, ?> input) {
            Map<String, Object> result = new LinkedHashMap<>();
            input.forEach((key, nested) -> result.put(String.valueOf(key), sanitize(nested)));
            return result;
        }
        if (value instanceof List<?> input) {
            List<Object> result = new ArrayList<>(input.size());
            for (Object nested : input) {
                result.add(sanitize(nested));
            }
            return result;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> sanitizedMap(Object value) {
        return (Map<String, Object>) sanitize(value);
    }
}
