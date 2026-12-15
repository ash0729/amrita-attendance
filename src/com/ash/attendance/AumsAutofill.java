package com.ash.attendance;

import android.content.Context;

import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.GeckoResult;

/**
 * GeckoView's login storage for the app's runtime. Only the AUMS origin is ever offered or saved: a fetch for any
 * other domain gets an empty list, and a save for any other origin is dropped.
 */
final class AumsAutofill implements Autocomplete.StorageDelegate {
    private final Context app;
    private final String profile;

    AumsAutofill(Context app) { this.app = app.getApplicationContext(); profile = AcademicProfile.id(app); }

    @Override
    public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch(String domain) {
        LoginVault.Login login = profile.equals(AcademicProfile.id(app)) && AumsLogin.isAllowedDomain(domain) ? LoginVault.load(app) : null;
        if (login == null) return GeckoResult.fromValue(new Autocomplete.LoginEntry[0]);
        Autocomplete.LoginEntry entry = new Autocomplete.LoginEntry.Builder()
                .guid("aums-login" + profile)
                .origin(login.origin)
                .formActionOrigin(login.origin)
                .username(login.user)
                .password(login.pass)
                .build();
        return GeckoResult.fromValue(new Autocomplete.LoginEntry[]{entry});
    }

    @Override
    public void onLoginSave(Autocomplete.LoginEntry entry) {
        if (!profile.equals(AcademicProfile.id(app)) || entry == null || !AumsLogin.isAllowedOrigin(entry.origin)
                || !AumsLogin.isAllowedFormAction(entry.formActionOrigin)) return;
        LoginVault.save(app, entry.origin, entry.username, entry.password);
    }
}
