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

    static String preferredMonth(String saved, String current) {
        return saved != null && saved.matches("[0-9]{4}-(0[1-9]|1[0-2])") ? saved : current;
    }

    static String scope(String preferredId, String currentId, String currentLabel) {
        String id = preferredId.isEmpty() ? currentId : preferredId;
        return id.isEmpty() ? ".term." + currentLabel : ".id." + id;
    }

    static boolean accepts(String preferred, String reportedId) {
        return preferred.isEmpty() || preferred.equals(reportedId);
    }
}
