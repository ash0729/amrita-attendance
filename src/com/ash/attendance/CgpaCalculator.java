package com.ash.attendance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Amrita B.Tech regulations (2023 onwards), R.16, R.20 and R.21. */
final class CgpaCalculator {
    private static final BigDecimal TEN = BigDecimal.TEN;
    private CgpaCalculator() {}

    static BigDecimal points(String raw) {
        switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "O": return TEN;
            case "A+": return new BigDecimal("9.5");
            case "A": return new BigDecimal("9");
            case "B+": return new BigDecimal("8");
            case "B": return new BigDecimal("7");
            case "C": return new BigDecimal("6");
            case "P": return new BigDecimal("5");
            case "F": case "FA": case "I": return BigDecimal.ZERO;
            default:
                try { return gpa(raw); }
                catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Use an Amrita letter grade or points from 0 to 10.");
                }
        }
    }

    static BigDecimal gpa(String raw) {
        BigDecimal n = decimal(raw, "Enter a value from 0 to 10.");
        if (n.signum() < 0 || n.compareTo(TEN) > 0) throw new IllegalArgumentException("Enter a value from 0 to 10.");
        return n;
    }

    static BigDecimal credits(String raw) {
        BigDecimal n = decimal(raw, "Enter credits greater than zero.");
        if (n.signum() <= 0 || n.compareTo(new BigDecimal("999")) > 0) {
            throw new IllegalArgumentException("Enter credits greater than zero (up to 999).");
        }
        return n;
    }

    private static BigDecimal decimal(String raw, String error) {
        String s = raw.trim().replace(',', '.');
        if (s.length() > 15 || !s.matches("(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) throw new IllegalArgumentException(error);
        return new BigDecimal(s);
    }

    static final class Totals {
        private BigDecimal credits = BigDecimal.ZERO;
        private BigDecimal weightedPoints = BigDecimal.ZERO;

        void add(BigDecimal grade, BigDecimal credit) {
            credits = credits.add(credit);
            weightedPoints = weightedPoints.add(grade.multiply(credit));
        }

        void combine(Totals other) {
            credits = credits.add(other.credits);
            weightedPoints = weightedPoints.add(other.weightedPoints);
        }

        boolean hasCredits() { return credits.signum() > 0; }

        String average() {
            return hasCredits() ? weightedPoints.divide(credits, 2, RoundingMode.HALF_UP).toPlainString() : "—";
        }
    }
}
