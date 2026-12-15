package com.ash.attendance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    static final String[] GRADES = {"O", "A+", "A", "B+", "B", "C", "P", "F", "FA", "I"};
    private static final Pattern NUMBER = Pattern.compile("(?i)(?:sem(?:ester)?[ .-]*)?0*([1-9][0-9]{0,3})");

    static int semesterNumber(String label) {
        Matcher m = NUMBER.matcher(label.trim());
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }

    static String format(BigDecimal number) { return number.stripTrailingZeros().toPlainString(); }

    static final class Course {
        String name = "", grade = "", credits = "", originalGrade = "", originalCredits = "";
        boolean imported;

        boolean changed() {
            return !imported || !grade.equals(originalGrade) || !credits.equals(originalCredits);
        }
    }

    static final class Term {
        String id = "", label = "", sgpa = "", credits = "", published = "", registered = "";
        boolean courses, future, edited;
        final ArrayList<Course> rows = new ArrayList<>();

        Totals total(boolean numeric) {
            Totals t = new Totals();
            if (!courses) {
                t.include(sgpa, credits, true);
            } else {
                for (Course row : rows) t.include(row.grade, row.credits, numeric);
                if (rows.isEmpty()) t.pending++;
                if (!registered.isEmpty() && t.pending == 0 && !t.matches(registered)) t.mismatch = true;
            }
            return t;
        }

        /** An incomplete course set cannot outrank the published semester result. */
        void chooseMode(boolean numeric) {
            courses = !rows.isEmpty();
            if (!courses || sgpa.isEmpty()) return;
            Totals t = total(numeric);
            courses = !t.partial() && t.hasCredits();
        }
    }

    static final class Totals {
        private BigDecimal credits = BigDecimal.ZERO;
        private BigDecimal weightedPoints = BigDecimal.ZERO;

        private BigDecimal ungraded = BigDecimal.ZERO;
        int pending;
        boolean mismatch;
        String error = "";

        void include(String grade, String credit, boolean numeric) {
            BigDecimal weight = null;
            try {
                if (!credit.isEmpty()) weight = credits(credit);
                if (!grade.isEmpty()) {
                    BigDecimal point = numeric ? gpa(grade) : points(grade);
                    if (weight != null) {
                        add(point, weight);
                        return;
                    }
                }
            } catch (IllegalArgumentException e) {
                if (error.isEmpty()) error = e.getMessage();
            }
            if (weight != null) ungraded = ungraded.add(weight);
            pending++;
        }

        void add(BigDecimal grade, BigDecimal credit) {
            credits = credits.add(credit);
            weightedPoints = weightedPoints.add(grade.multiply(credit));
        }

        void combine(Totals other) {
            credits = credits.add(other.credits);
            weightedPoints = weightedPoints.add(other.weightedPoints);
            ungraded = ungraded.add(other.ungraded);
            pending += other.pending;
            mismatch |= other.mismatch;
            if (error.isEmpty()) error = other.error;
        }

        boolean hasCredits() { return credits.signum() > 0; }

        boolean partial() { return pending > 0 || mismatch; }
        String counted() { return format(credits); }
        String remaining() { return ungraded.signum() == 0 ? "" : format(ungraded); }
        boolean matches(String raw) {
            try { return credits.compareTo(credits(raw)) == 0; }
            catch (IllegalArgumentException e) { return false; }
        }

        /** Conservative minimum to reach the unrounded target, rounded UP for a two-place input. */
        BigDecimal required(String target, String remaining) {
            BigDecimal left = credits(remaining);
            BigDecimal needed = gpa(target).multiply(credits.add(left)).subtract(weightedPoints);
            return needed.max(BigDecimal.ZERO).divide(left, 2, RoundingMode.CEILING);
        }

        String maximum(String remaining) {
            Totals best = new Totals();
            best.combine(this);
            best.add(TEN, credits(remaining));
            return best.average();
        }

        String average() {
            return hasCredits() ? weightedPoints.divide(credits, 2, RoundingMode.HALF_UP).toPlainString() : "—";
        }
    }
}
