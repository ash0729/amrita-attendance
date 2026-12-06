package com.ash.attendance;

final class AttendanceTermTest {
    public static void main(String[] args) {
        String label = "2026-27 Odd Sem";
        if (!"13".equals(AttendanceTerm.verifiedId(" 13 ", label, label))) throw new AssertionError("matching term");
        if (!"".equals(AttendanceTerm.verifiedId("13", label, "2026-27 Even Sem"))) throw new AssertionError("mismatched rows");
        if (!"".equals(AttendanceTerm.verifiedId("13", "", ""))) throw new AssertionError("missing term");
        if (!AttendanceTerm.accepts("", "13")) throw new AssertionError("automatic");
        if (!AttendanceTerm.accepts("13", "13")) throw new AssertionError("sticky match");
        if (AttendanceTerm.accepts("13", "14") || AttendanceTerm.accepts("13", "")) throw new AssertionError("sticky mismatch");
        System.out.println("6 attendance term checks passed");
    }
}
