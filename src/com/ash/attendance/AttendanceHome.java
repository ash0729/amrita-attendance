package com.ash.attendance;

import java.util.Locale;

/** Home-list helpers: shortage-first order and course search, without Android UI types. */
final class AttendanceHome {
    static final int FILTER_ALL = 0;
    static final int FILTER_BELOW = 1;

    private AttendanceHome() { }

    static boolean belowTarget(double pct, int total, int target) {
        return total > 0 && pct < target;
    }

    /** Below-target courses first, then lowest percentage, then name. */
    static int compare(double pctA, int totalA, String nameA,
                       double pctB, int totalB, String nameB, int target) {
        boolean belowA = belowTarget(pctA, totalA, target);
        boolean belowB = belowTarget(pctB, totalB, target);
        if (belowA != belowB) return belowA ? -1 : 1;
        int byPct = Double.compare(pctA, pctB);
        if (byPct != 0) return byPct;
        String left = nameA == null ? "" : nameA;
        String right = nameB == null ? "" : nameB;
        return left.compareToIgnoreCase(right);
    }

    static boolean matches(String code, String name, String title, double pct, int total,
                           int filter, String query, int target) {
        if (filter == FILTER_BELOW && !belowTarget(pct, total, target)) return false;
        if (query == null) return true;
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) return true;
        return contains(code, needle) || contains(name, needle) || contains(title, needle);
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }
}
