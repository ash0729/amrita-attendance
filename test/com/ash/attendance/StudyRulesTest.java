package com.ash.attendance;

import java.time.Instant;

public final class StudyRulesTest {
    public static void main(String[] args) {
        String base = StudyRules.ORIGIN;
        String file = "/access/content/group/1001/week1/reading/lecture%201.pdf";
        assert StudyRules.allowed(base + file);
        assert StudyRules.allowed(base + "/portal/site/1001/tool/rsc-1001");
        assert StudyRules.page("/portal/site/1001", "1001");
        assert !StudyRules.page("/portal/site/10010", "1001");
        assert !StudyRules.file(file, "1002");
        for (String bad : new String[]{"https://example.org" + file, base + "/portal/logout",
                base + file + "?token=x", base + file + "#fragment", base + file + ";foo",
                base + "/access/content/group/1001/%2e%2e/fake", base + file + "%2f",
                base + "/portal/site/1001/tool/../foo", base + "/portal/site/1001?query=x"})
            assert !StudyRules.allowed(bad) : bad;
        long expected = Instant.parse("2026-09-05T12:30:00Z").toEpochMilli();
        assert StudyRules.deadline("2026-09-05 18:00") == expected;
        assert StudyRules.deadline("Sep 5, 2026 6:00 pm IST") == expected;
        assert StudyRules.deadline("2026-02-29 09:00") == 0;
        assert StudyRules.deadline("2026-09-05") == 0;
        assert StudyRules.deadline("Sep 5, 2026 6:00 pm UTC") == 0;
        assert StudyRules.matchesFilter(1, "Note", "Week one", "");
        assert StudyRules.matchesFilter(2, "Resource", "Presentation", base + file + ".PPTX");
        assert StudyRules.matchesFilter(3, "Resource", "Lab manual", "");
        assert !StudyRules.matchesFilter(3, "Resource", "Collaboration", "");
        assert StudyRules.matchesFilter(4, "Resource", "Page", base + "/portal/site/1001");
        assert !StudyRules.matchesFilter(4, "Resource", "File", base + file);
        assert StudyRules.complete("Submitted");
        assert !StudyRules.complete("Not submitted");
        System.out.println("Study link, deadline and status checks passed");
    }
}
