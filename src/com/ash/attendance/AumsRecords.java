package com.ash.attendance;

import java.util.regex.Pattern;

/**
 * Checks on AUMS records sent by the browser bridge. Pure Java (no Android, no org.json) so test.sh can run it on a
 * plain JVM. Values are bounded and matched whole; anything off-pattern is refused, not trimmed.
 */
final class AumsRecords {
    private AumsRecords() { }

    static final String HOST = "aumscb.amrita.edu";
    static final String GRADES_PATH = "/aums/Jsp/StudentGrade/StudentPerformanceWithSurvey.jsp";
    static final String MARKS_PATH = "/aums/Jsp/Marks/ViewPublishedMark.jsp";
    static final String REGISTRATION_PATH = "/aums/Jsp/StudentCourseRegistration/RegisteredStudentsReports.jsp";
    static final int MAX_MESSAGE = 60000;
    static final int MAX_NAME = 120;
    static final int MAX_TEXT = 60;
    static final int MAX_ITEMS = 200;

    /** Amrita course codes across programmes: 24CYS214, M.Tech 23HU601, MCA 25CSA501A, MBA 23GM101C, 19JAP2313. */
    private static final Pattern CODE = Pattern.compile("(?:\\d{2}[A-Z]{2,6}\\d{3,4}[A-Z]?|[A-Z]{2,6}\\d{3,4})");
    private static final Pattern GRADE = Pattern.compile("[A-Z][+-]?|P|F|FA|AB|I|W|NP");
    private static final Pattern NUMBER = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?|NP");
    private static final Pattern SEM_VALUE = Pattern.compile("\\d{1,4}");
    private static final Pattern SEM_LABEL = Pattern.compile("[A-Za-z0-9 .\\-]{1,12}");

    /** Only the three AUMS result pages may send records; the path is compared whole, never as a prefix. */
    static boolean isRecordPath(String path) {
        return GRADES_PATH.equals(path) || MARKS_PATH.equals(path) || REGISTRATION_PATH.equals(path);
    }

    static boolean validKind(String kind) {
        return "grades".equals(kind) || "marks".equals(kind) || "registration".equals(kind);
    }

    static boolean validSemValue(String value) {
        return value != null && SEM_VALUE.matcher(value).matches();
    }

    static boolean validSemLabel(String label) {
        return label != null && SEM_LABEL.matcher(label).matches();
    }

    static boolean validCode(String code) {
        return code != null && CODE.matcher(code).matches();
    }

    /** A letter grade, P, F, AB, I, W or NP. Empty means the portal showed none. */
    static boolean validGrade(String grade) {
        return grade != null && (grade.isEmpty() || grade.length() <= 4 && GRADE.matcher(grade).matches());
    }

    /** Marks, credits, SGPA and CGPA: up to three digits with up to two decimals, or NP. */
    static boolean validNumber(String number) {
        return number != null && number.length() <= 6 && NUMBER.matcher(number).matches();
    }

    static boolean validName(String name) {
        return validText(name, MAX_NAME);
    }

    /** Free text no longer than max, without control characters. Empty is allowed. */
    static boolean validText(String text, int max) {
        if (text == null || text.length() > max) return false;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) return false;
        }
        return true;
    }
}
