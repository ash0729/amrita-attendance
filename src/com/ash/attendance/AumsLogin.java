package com.ash.attendance;

/**
 * The only origin the app will ever save, fill or offer a saved AUMS sign-in for. Pure Java so the host tests can
 * check it. Matching is exact: no other scheme, host, port or userinfo gets through.
 */
final class AumsLogin {
    static final String ORIGIN = "https://aumscb.amrita.edu";
    static final String HOST = "aumscb.amrita.edu";

    private AumsLogin() { }

    /** True only for exactly https://aumscb.amrita.edu. */
    static boolean isAllowedOrigin(String origin) {
        return ORIGIN.equals(origin);
    }

    /** The registrable domain GeckoView asks the storage delegate about when a page on aumscb.amrita.edu loads. */
    static final String BASE_DOMAIN = "amrita.edu";

    /**
     * True for the storage delegate's domain argument on AUMS. GeckoView passes the base domain ("amrita.edu"), so a
     * fetch from any amrita.edu page gets the saved entry; Gecko then fills it only where the page origin equals the
     * entry's origin, https://aumscb.amrita.edu (and onLoginSelect checks that origin again).
     */
    static boolean isAllowedDomain(String domain) {
        return BASE_DOMAIN.equals(domain) || HOST.equals(domain) || isAllowedOrigin(domain);
    }

    /** A form may post to the same origin, or the field may be unset (same-page form). */
    static boolean isAllowedFormAction(String formActionOrigin) {
        return formActionOrigin == null || formActionOrigin.isEmpty() || isAllowedOrigin(formActionOrigin);
    }
}
