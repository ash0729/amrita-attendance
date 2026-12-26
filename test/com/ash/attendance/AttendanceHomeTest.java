package com.ash.attendance;

final class AttendanceHomeTest {
    public static void main(String[] args) {
        if (!AttendanceHome.belowTarget(74.9, 20, 75)) throw new AssertionError("below");
        if (AttendanceHome.belowTarget(75.0, 20, 75)) throw new AssertionError("on target");
        if (AttendanceHome.belowTarget(40, 0, 75)) throw new AssertionError("no classes");

        if (AttendanceHome.compare(70, 20, "Zebra", 90, 20, "Alpha", 75) >= 0)
            throw new AssertionError("shortage first");
        if (AttendanceHome.compare(80, 20, "Beta", 90, 20, "Alpha", 75) >= 0)
            throw new AssertionError("lower percent first among safe");
        if (AttendanceHome.compare(80, 20, "Alpha", 80, 20, "Beta", 75) >= 0)
            throw new AssertionError("name tie-break");

        if (!AttendanceHome.matches("TEST101", "Design Studio", "Design Studio", 90, 20,
                AttendanceHome.FILTER_ALL, "", 75)) throw new AssertionError("all");
        if (AttendanceHome.matches("TEST101", "Design Studio", "Design Studio", 90, 20,
                AttendanceHome.FILTER_BELOW, "", 75)) throw new AssertionError("hide safe");
        if (!AttendanceHome.matches("TEST105", "Laboratory", "Laboratory", 70, 20,
                AttendanceHome.FILTER_BELOW, "lab", 75)) throw new AssertionError("query and filter");
        if (AttendanceHome.matches("TEST101", "Design Studio", "Design Studio", 90, 20,
                AttendanceHome.FILTER_ALL, "math", 75)) throw new AssertionError("query miss");
        if (!AttendanceHome.matches("22MAT101", "Applied Mathematics", "Applied Mathematics", 85, 20,
                AttendanceHome.FILTER_ALL, "MAT", 75)) throw new AssertionError("code query");
        System.out.println("10 attendance home checks passed");
    }
}
