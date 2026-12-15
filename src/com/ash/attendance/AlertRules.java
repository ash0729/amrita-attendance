package com.ash.attendance;

final class AlertRules {
    private AlertRules() {}
    static int risk(int present, int total, int target) {
        if (total <= 0 || present < 0 || present > total) return 0;
        if (100L * present < (long) target * total) return 3;
        return 100L * present < (long) target * (total + 1) ? 4 : 0;
    }
    static boolean due(long deadline, long now) {
        return deadline > now && deadline - now <= 86_400_000L;
    }
}
