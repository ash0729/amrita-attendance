package com.ash.attendance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Uses saved attendance and the weekly timetable to say which upcoming periods can be missed. */
final class SkipAdvice {
    private SkipAdvice() { }

    static final String[] DAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};

    static final class Slot {
        final String day, code, name;
        final int period;

        Slot(String day, int period, String code, String name) {
            this.day = day;
            this.period = period;
            this.code = code;
            this.name = name;
        }
    }

    static final class Course {
        final String code, name;
        final int attended, total;

        Course(String code, String name, int attended, int total) {
            this.code = code;
            this.name = name;
            this.attended = attended;
            this.total = total;
        }
    }

    static int missable(int attended, int total, int target) {
        if (total <= 0) return 0;
        int slack = 100 * attended - target * total;
        return slack >= 0 ? slack / target : 0;
    }

    static boolean canMiss(int attended, int total, int extra, int target) {
        if (extra <= 0) return true;
        if (total < 0 || attended < 0) return false;
        return 100 * attended >= target * (total + extra);
    }

    static String dayName(int calendarDay) {
        return switch (calendarDay) {
            case java.util.Calendar.MONDAY -> "Monday";
            case java.util.Calendar.TUESDAY -> "Tuesday";
            case java.util.Calendar.WEDNESDAY -> "Wednesday";
            case java.util.Calendar.THURSDAY -> "Thursday";
            case java.util.Calendar.FRIDAY -> "Friday";
            case java.util.Calendar.SATURDAY -> "Saturday";
            default -> "Sunday";
        };
    }

    static String nextDay(String day) {
        for (int i = 0; i < DAYS.length; i++) if (DAYS[i].equals(day)) return DAYS[(i + 1) % DAYS.length];
        return "Monday";
    }

    static List<Slot> onDay(List<Slot> slots, String day) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : slots) if (day.equals(s.day)) out.add(s);
        out.sort((a, b) -> Integer.compare(a.period, b.period));
        return out;
    }

    /** Period-by-period plan for one day. */
    static String plan(List<Slot> slots, Map<String, Course> courses, String day, int target) {
        List<Slot> today = onDay(slots, day);
        if (today.isEmpty()) return "No classes saved for " + day + ".";
        Map<String, Integer> budget = new LinkedHashMap<>();
        for (Course c : courses.values()) budget.put(c.code, missable(c.attended, c.total, target));
        List<String> skip = new ArrayList<>();
        List<String> attend = new ArrayList<>();
        for (Slot s : today) {
            Course c = courses.get(s.code);
            if (c == null) {
                for (Course x : courses.values()) if (x.code.equalsIgnoreCase(s.code)) { c = x; break; }
            }
            int left = c == null ? 0 : budget.getOrDefault(c.code, 0);
            String label = "period " + s.period + " · " + (s.name.isEmpty() ? s.code : s.name);
            if (c != null && left > 0 && canMiss(c.attended, c.total, 1, target)) {
                skip.add(label);
                budget.put(c.code, left - 1);
                // Spending one miss changes the running total used by later periods of the same course.
                courses.put(c.code, new Course(c.code, c.name, c.attended, c.total + 1));
            } else {
                attend.add(label);
            }
        }
        if (attend.isEmpty()) return "You can skip " + day + ": " + join(skip) + ". Attendance stays at or above " + target + "%.";
        if (skip.isEmpty()) return "Attend every " + day + " class. None of them has spare attendance.";
        return "Attend " + join(attend) + ". You can skip " + join(skip) + ".";
    }

    static Map<String, Course> copy(Map<String, Course> courses) {
        return new LinkedHashMap<>(courses);
    }

    private static String join(List<String> parts) {
        if (parts.size() == 1) return parts.get(0);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) b.append(i == parts.size() - 1 ? " and " : ", ");
            b.append(parts.get(i));
        }
        return b.toString();
    }

    static String normalizeDay(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        for (String day : DAYS) if (day.toLowerCase(Locale.ROOT).startsWith(s) || s.startsWith(day.toLowerCase(Locale.ROOT)))
            return day;
        return "";
    }
}
