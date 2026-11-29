package com.ash.attendance;

/** Host-side checks for the AUMS sign-in origin rules. Run by test.sh. */
public class AumsLoginTest {
    private static int failures;
    private static int checks;

    static void eq(String name, boolean want, boolean got) {
        checks++;
        if (want != got) {
            failures++;
            System.out.println("FAIL " + name + ": want " + want + " got " + got);
        }
    }

    public static void main(String[] args) {
        eq("exact origin", true, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu"));
        eq("http rejected", false, AumsLogin.isAllowedOrigin("http://aumscb.amrita.edu"));
        eq("port rejected", false, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu:8443"));
        eq("explicit 443 rejected", false, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu:443"));
        eq("suffix host rejected", false, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu.evil.com"));
        eq("prefix host rejected", false, AumsLogin.isAllowedOrigin("https://evilaumscb.amrita.edu"));
        eq("userinfo rejected", false, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu@evil.com"));
        eq("userinfo prefix rejected", false, AumsLogin.isAllowedOrigin("https://user@aumscb.amrita.edu"));
        eq("trailing slash rejected", false, AumsLogin.isAllowedOrigin("https://aumscb.amrita.edu/"));
        eq("other host rejected", false, AumsLogin.isAllowedOrigin("https://students.amrita.edu"));
        eq("upper case rejected", false, AumsLogin.isAllowedOrigin("https://AUMSCB.amrita.edu"));
        eq("null rejected", false, AumsLogin.isAllowedOrigin(null));
        eq("empty rejected", false, AumsLogin.isAllowedOrigin(""));

        eq("domain host", true, AumsLogin.isAllowedDomain("aumscb.amrita.edu"));
        eq("domain origin", true, AumsLogin.isAllowedDomain("https://aumscb.amrita.edu"));
        eq("domain suffix rejected", false, AumsLogin.isAllowedDomain("aumscb.amrita.edu.evil.com"));
        eq("base domain GeckoView passes", true, AumsLogin.isAllowedDomain("amrita.edu"));
        eq("other base domain rejected", false, AumsLogin.isAllowedDomain("evil-amrita.edu"));
        eq("base domain lookalike rejected", false, AumsLogin.isAllowedDomain("amrita.edu.evil.com"));
        eq("domain null rejected", false, AumsLogin.isAllowedDomain(null));

        eq("form action unset", true, AumsLogin.isAllowedFormAction(null));
        eq("form action empty", true, AumsLogin.isAllowedFormAction(""));
        eq("form action same origin", true, AumsLogin.isAllowedFormAction("https://aumscb.amrita.edu"));
        eq("form action other host rejected", false, AumsLogin.isAllowedFormAction("https://evil.example"));
        eq("form action http rejected", false, AumsLogin.isAllowedFormAction("http://aumscb.amrita.edu"));

        System.out.println("AumsLoginTest: " + checks + " checks, " + failures + " failures");
        if (failures != 0) System.exit(1);
    }
}
