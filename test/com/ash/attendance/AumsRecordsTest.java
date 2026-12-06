package com.ash.attendance;

/** Plain main() test runner for AumsRecords; run through test.sh. */
public final class AumsRecordsTest {
    static int checks, failed;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got))) {
            failed++;
            System.out.println("FAIL " + what + ": want <" + want + "> got <" + got + ">");
        }
    }

    static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }

    public static void main(String[] args) {
        paths();
        kinds();
        semesters();
        codes();
        grades();
        numbers();
        text();
        System.out.println(checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void paths() {
        eq("grades path", true, AumsRecords.isRecordPath("/aums/Jsp/StudentGrade/StudentPerformanceWithSurvey.jsp"));
        eq("marks path", true, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewPublishedMark.jsp"));
        eq("registration path", true,
                AumsRecords.isRecordPath("/aums/Jsp/StudentCourseRegistration/RegisteredStudentsReports.jsp"));
        eq("other aums page", false, AumsRecords.isRecordPath("/aums/Jsp/Core_Common/index.jsp"));
        eq("other marks page", false, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewMarks.jsp"));
        eq("portal path", false, AumsRecords.isRecordPath("/portal"));
        eq("traversal", false, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewPublishedMark.jsp/../x"));
        eq("suffix smuggling", false, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewPublishedMark.jsp.html"));
        eq("prefix only", false, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewPublishedMark"));
        eq("trailing slash", false, AumsRecords.isRecordPath("/aums/Jsp/Marks/ViewPublishedMark.jsp/"));
        eq("null path", false, AumsRecords.isRecordPath(null));
        eq("host constant", "aumscb.amrita.edu", AumsRecords.HOST);
    }

    static void kinds() {
        eq("grades kind", true, AumsRecords.validKind("grades"));
        eq("marks kind", true, AumsRecords.validKind("marks"));
        eq("registration kind", true, AumsRecords.validKind("registration"));
        eq("upper-case kind", false, AumsRecords.validKind("Grades"));
        eq("unknown kind", false, AumsRecords.validKind("attendance"));
        eq("null kind", false, AumsRecords.validKind(null));
    }

    static void semesters() {
        eq("sem 7", true, AumsRecords.validSemValue("7"));
        eq("sem 231", true, AumsRecords.validSemValue("231"));
        eq("sem 4 digits", true, AumsRecords.validSemValue("9999"));
        eq("sem 5 digits", false, AumsRecords.validSemValue("12345"));
        eq("sem empty", false, AumsRecords.validSemValue(""));
        eq("sem letters", false, AumsRecords.validSemValue("7a"));
        eq("sem sign", false, AumsRecords.validSemValue("-7"));
        eq("sem null", false, AumsRecords.validSemValue(null));
        eq("label 3", true, AumsRecords.validSemLabel("3"));
        eq("label vacation", true, AumsRecords.validSemLabel("Vacation"));
        eq("label 12 chars", true, AumsRecords.validSemLabel(repeat('a', 12)));
        eq("label 13 chars", false, AumsRecords.validSemLabel(repeat('a', 13)));
        eq("label markup", false, AumsRecords.validSemLabel("<b>3</b>"));
        eq("label empty", false, AumsRecords.validSemLabel(""));
    }

    static void codes() {
        eq("code ok", true, AumsRecords.validCode("21FAK101"));
        eq("code lower", false, AumsRecords.validCode("21fak101"));
        eq("code short", false, AumsRecords.validCode("21FAK10"));
        eq("code 4 digits (19JAP2313)", true, AumsRecords.validCode("19JAP2313"));
        eq("code M.Tech 2 letters", true, AumsRecords.validCode("23HU601"));
        eq("code MCA suffix", true, AumsRecords.validCode("25CSA501A"));
        eq("code MBA suffix", true, AumsRecords.validCode("23GM101C"));
        eq("code minor suffix", true, AumsRecords.validCode("23MEE231M"));
        eq("code 5 digits", false, AumsRecords.validCode("21FAK10111"));
        eq("code two suffix letters", false, AumsRecords.validCode("25CSA501AB"));
        eq("code 1 letter", false, AumsRecords.validCode("24C214"));
        eq("code 5 letters", true, AumsRecords.validCode("24CYSEE214"));
        eq("legacy course code", true, AumsRecords.validCode("AES211"));
        eq("compound code", false, AumsRecords.validCode("AES211/19EM703"));
        eq("code year only", false, AumsRecords.validCode("2025"));
        eq("code space", false, AumsRecords.validCode("21FAK101 "));
        eq("code null", false, AumsRecords.validCode(null));
    }

    static void grades() {
        eq("grade A+", true, AumsRecords.validGrade("A+"));
        eq("grade B", true, AumsRecords.validGrade("B"));
        eq("grade C-", true, AumsRecords.validGrade("C-"));
        eq("grade NP", true, AumsRecords.validGrade("NP"));
        eq("grade AB", true, AumsRecords.validGrade("AB"));
        eq("grade empty", true, AumsRecords.validGrade(""));
        eq("grade lower", false, AumsRecords.validGrade("a"));
        eq("grade word", false, AumsRecords.validGrade("Absent"));
        eq("grade markup", false, AumsRecords.validGrade("<a>"));
        eq("grade null", false, AumsRecords.validGrade(null));
    }

    static void numbers() {
        eq("number 9.12", true, AumsRecords.validNumber("9.12"));
        eq("number 18.5", true, AumsRecords.validNumber("18.5"));
        eq("number 3", true, AumsRecords.validNumber("3"));
        eq("number NP", true, AumsRecords.validNumber("NP"));
        eq("number 4 digits", false, AumsRecords.validNumber("1000"));
        eq("number 3 decimals", false, AumsRecords.validNumber("9.123"));
        eq("number negative", false, AumsRecords.validNumber("-1"));
        eq("number NaN", false, AumsRecords.validNumber("NaN"));
        eq("number empty", false, AumsRecords.validNumber(""));
        eq("number null", false, AumsRecords.validNumber(null));
    }

    static void text() {
        eq("name ok", true, AumsRecords.validName("Fake Course"));
        eq("name empty allowed", true, AumsRecords.validName(""));
        eq("name 120", true, AumsRecords.validName(repeat('n', 120)));
        eq("name 121", false, AumsRecords.validName(repeat('n', 121)));
        eq("name newline", false, AumsRecords.validName("Fake\nCourse"));
        eq("name tab", false, AumsRecords.validName("Fake\tCourse"));
        eq("name null", false, AumsRecords.validName(null));
        eq("term 60", true, AumsRecords.validText(repeat('t', 60), AumsRecords.MAX_TEXT));
        eq("term 61", false, AumsRecords.validText(repeat('t', 61), AumsRecords.MAX_TEXT));
    }
}
