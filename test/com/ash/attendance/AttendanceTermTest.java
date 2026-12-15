package com.ash.attendance;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class AttendanceTermTest {
    public static void main(String[] args) {
        String label = "2026-27 Odd Sem";
        if (!"13".equals(AttendanceTerm.verifiedId(" 13 ", label, label))) throw new AssertionError("matching term");
        if (!"".equals(AttendanceTerm.verifiedId("13", label, "2026-27 Even Sem"))) throw new AssertionError("mismatched rows");
        if (!"".equals(AttendanceTerm.verifiedId("13", "", ""))) throw new AssertionError("missing term");
        if (!"13".equals(AttendanceTerm.verifiedId("13", " " + label, label + " "))) throw new AssertionError("trim label");
        if (!"".equals(AttendanceTerm.verifiedId("13", " ", " "))) throw new AssertionError("blank label");
        if (!AttendanceTerm.accepts("", "13")) throw new AssertionError("automatic");
        if (!AttendanceTerm.accepts("13", "13")) throw new AssertionError("sticky match");
        if (AttendanceTerm.accepts("13", "14") || AttendanceTerm.accepts("13", "")) throw new AssertionError("sticky mismatch");

        Set<String> months = new HashSet<String>(Arrays.asList("2026-09", "2026-12", "2026-10"));
        if (!"2026-10".equals(AttendanceTerm.resolveMonth(months, "2026-10", "2026-12"))) throw new AssertionError("saved month");
        if (!"2026-09".equals(AttendanceTerm.resolveMonth(months, "2026-01", "2026-09"))) throw new AssertionError("stale saved uses current");
        if (!"2026-12".equals(AttendanceTerm.resolveMonth(months, null, "2026-12"))) throw new AssertionError("null saved uses current");
        if (!"2026-12".equals(AttendanceTerm.resolveMonth(months, "2026-01", "2027-01"))) throw new AssertionError("newest when neither available");
        if (!"2026-12".equals(AttendanceTerm.resolveMonth(months, null, null))) throw new AssertionError("unordered newest");
        if (AttendanceTerm.resolveMonth(Collections.<String>emptySet(), "2026-10", "2026-12") != null) throw new AssertionError("empty set");

        assert "2026-01".equals(AttendanceTerm.preferredMonth("2026-01", "2026-09"));
        assert "2026-09".equals(AttendanceTerm.preferredMonth(null, "2026-09"));
        assert "2026-09".equals(AttendanceTerm.preferredMonth("2026-13", "2026-09"));
        assert AttendanceTerm.scope("", "12", label).equals(AttendanceTerm.scope("12", "13", label));
        assert !AttendanceTerm.scope("11", "12", label).equals(AttendanceTerm.scope("", "12", label));
        assert !AttendanceTerm.scope("", "", label).equals(AttendanceTerm.scope("", "", "2027-28 Odd Sem"));
        System.out.println("20 attendance term checks passed");
    }
}
