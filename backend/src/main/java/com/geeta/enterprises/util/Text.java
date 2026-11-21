package com.geeta.enterprises.util;

public final class Text {

    private Text() {
    }

    public static String clean(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    public static String clean(Object value, int maxLength) {
        String text = clean(value);
        if (maxLength > 0 && text.length() > maxLength) {
            return text.substring(0, maxLength).trim();
        }
        return text;
    }

    public static boolean blank(Object value) {
        return clean(value).isBlank();
    }
}
