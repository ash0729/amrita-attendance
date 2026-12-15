package com.ash.attendance;

import java.util.Collections;
import java.util.Set;

/** A saved term matches only when the portal’s selected option and reported term agree. */
final class AttendanceTerm {
    private AttendanceTerm() {}

    static String verifiedId(String optionId, String optionLabel, String reportedTerm) {
        if (optionId == null || optionLabel == null || reportedTerm == null
                || optionLabel.trim().isEmpty() || !optionLabel.trim().equals(reportedTerm.trim())) return "";
        return optionId.trim();
    }

    /** The portal supplies zero-padded yyyy-MM keys, so natural order is chronological. */
    static String resolveMonth(Set<String> available, String saved, String current) {
        if (available.isEmpty()) return null;
        if (saved != null && available.contains(saved)) return saved;
        if (current != null && available.contains(current)) return current;
        return Collections.max(available);
    }

    static boolean accepts(String preferred, String reportedId) {
        return preferred.isEmpty() || preferred.equals(reportedId);
    }
}
