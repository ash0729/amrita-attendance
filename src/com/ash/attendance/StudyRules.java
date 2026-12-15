package com.ash.attendance;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only portal navigation and content links, never form actions, fragments or query parameters. */
final class StudyRules {
    static final String ORIGIN = "https://" + AumsRecords.HOST;
    static final ZoneId CAMPUS = ZoneId.of("Asia/Kolkata");
    private static final Pattern SITE = Pattern.compile("[A-Za-z0-9_-]{1,80}");
    private static final Pattern PAGE = Pattern.compile("/portal/site/[A-Za-z0-9_-]{1,80}(/(page|tool)/[A-Za-z0-9_-]{1,80})?/?");
    private static final Pattern UNSAFE = Pattern.compile("(?i)%(?:2f|5c|25|00|0a|0d|3b)");
    private StudyRules() { }

    static boolean site(String id) { return id != null && SITE.matcher(id).matches(); }

    static boolean page(String path, String id) {
        return site(id) && PAGE.matcher(path).matches() && path.split("/")[3].equals(id);
    }

    static boolean file(String path, String id) {
        if (!site(id) || !path.startsWith("/access/content/group/" + id + "/")
                || path.endsWith("/") || path.length() > 1500 || UNSAFE.matcher(path).find()) return false;
        try {
            String decoded = URI.create(path).getPath();
            return !path.contains("?") && !path.contains("#") && !decoded.contains(";")
                    && !decoded.contains("/../") && !decoded.contains("/./")
                    && !decoded.endsWith("/..") && !decoded.endsWith("/.") && !decoded.contains("//");
        } catch (IllegalArgumentException e) { return false; }
    }

    static boolean allowed(String url) {
        if (url == null || !url.startsWith(ORIGIN + "/")) return false;
        String path = url.substring(ORIGIN.length());
        if (PAGE.matcher(path).matches()) return true;
        String[] parts = path.split("/", 6);
        return parts.length == 6 && file(path, parts[4]);
    }

    // Do not infer midnight or a year when the portal omits part of the deadline.
    static long deadline(String raw) {
        String clean = raw.trim().replaceAll("\\s+", " ").replaceFirst("(?i) IST$", "");
        for (String pattern : new String[]{"uuuu-MM-dd HH:mm", "uuuu-MM-dd'T'HH:mm",
                "MMM d, uuuu h:mm a", "MMM d, uuuu, h:mm a", "d MMM uuuu HH:mm", "d MMM uuuu h:mm a"}) {
            DateTimeFormatter f = new DateTimeFormatterBuilder().parseCaseInsensitive()
                    .appendPattern(pattern).toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
            try { return LocalDateTime.parse(clean, f).atZone(CAMPUS).toInstant().toEpochMilli(); }
            catch (DateTimeParseException ignored) { }
        }
        return 0;
    }

    static boolean matchesFilter(int filter, String kind, String title, String url) {
        String name = title.toLowerCase(Locale.ROOT);
        return switch (filter) {
            case 1 -> "Note".equals(kind) || name.matches(".*\\bnotes?\\b.*");
            case 2 -> name.matches(".*\\bslides?\\b.*") || (name + " " + url.toLowerCase(Locale.ROOT)).matches(".*\\.pptx?( |$).*");
            case 3 -> name.matches(".*\\b(labs?|laboratory)\\b.*");
            case 4 -> !url.isEmpty() && !url.startsWith(ORIGIN + "/access/content/group/");
            default -> true;
        };
    }

    static boolean complete(String status) {
        return status.matches("(?i)(done|submitted|graded|returned|completed|closed)");
    }
}
