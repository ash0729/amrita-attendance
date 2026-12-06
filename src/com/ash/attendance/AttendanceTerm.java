package com.ash.attendance;

/** A saved term matches only when the portal’s selected option and reported term agree. */
final class AttendanceTerm {
    private AttendanceTerm() {}

    static String verifiedId(String optionId, String optionLabel, String reportedTerm) {
        if (optionId == null || optionLabel == null || reportedTerm == null
                || optionLabel.isEmpty() || !optionLabel.equals(reportedTerm)) return "";
        return optionId.trim();
    }

    static boolean accepts(String preferred, String reportedId) {
        return preferred.isEmpty() || preferred.equals(reportedId);
    }
}
