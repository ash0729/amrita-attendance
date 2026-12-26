package com.ash.attendance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SkipAdviceTest {
    static int checks;

    static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        check(SkipAdvice.missable(20, 24, 75) == 2, "20/24 can miss 2");
        check(SkipAdvice.canMiss(20, 24, 2, 75), "missing 2 keeps 20/26 at 76.9");
        check(!SkipAdvice.canMiss(20, 24, 3, 75), "missing 3 drops 20/27 below 75");
        check("Tuesday".equals(SkipAdvice.nextDay("Monday")), "Monday looks ahead to Tuesday");

        List<SkipAdvice.Slot> slots = new ArrayList<>();
        slots.add(new SkipAdvice.Slot("Tuesday", 1, "24CYS213", "System Security"));
        slots.add(new SkipAdvice.Slot("Tuesday", 2, "24CYS213", "System Security"));
        slots.add(new SkipAdvice.Slot("Tuesday", 4, "24CYS212", "Multimedia Processing"));
        Map<String, SkipAdvice.Course> courses = new LinkedHashMap<>();
        courses.put("24CYS213", new SkipAdvice.Course("24CYS213", "System Security", 12, 13));
        courses.put("24CYS212", new SkipAdvice.Course("24CYS212", "Multimedia Processing", 20, 24));
        String plan = SkipAdvice.plan(slots, SkipAdvice.copy(courses), "Tuesday", 75);
        check(plan.contains("skip"), "Tuesday plan mentions skippable periods");
        check(plan.contains("System Security") || plan.contains("Multimedia"), "Tuesday plan names courses");
        check(SkipAdvice.plan(slots, courses, "Monday", 75).contains("No classes"), "empty day");
        System.out.println(checks + " skip advice checks passed");
    }
}
