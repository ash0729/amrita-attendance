package com.ash.attendance;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Presentation only. Keep original labels for portal matching, storage and course IDs. */
final class AcademicFormat {
    private AcademicFormat() {}

    private static final Pattern TERM = Pattern.compile(
            "(?i)\\b(\\d{4})\\s*[-–—/]\\s*(?:\\d{2})?(\\d{2})\\s+(odd|even)\\s+sem(?:ester)?\\b");

    static String term(String source) {
        Matcher match = TERM.matcher(source);
        if (!match.find()) return source;
        String season = "odd".equalsIgnoreCase(match.group(3)) ? "Odd" : "Even";
        return match.replaceFirst("$1-$2 " + season + " Sem");
    }

    static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value);
    }

    static String mark(String raw) {
        String value = raw.trim();
        if (!value.matches("[0-9]+(?:\\.[0-9]+)?\\s*%")) return raw;
        return percent(Double.parseDouble(value.substring(0, value.length() - 1).trim()));
    }
}
