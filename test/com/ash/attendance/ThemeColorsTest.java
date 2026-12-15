package com.ash.attendance;

import java.util.HashSet;
import java.util.Set;

/** Plain main() test runner for ThemeColors; run through test.sh. */
public final class ThemeColorsTest {
    static int checks, failed;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got))) {
            failed++;
            System.out.println("FAIL " + what + ": want <" + want + "> got <" + got + ">");
        }
    }

    static void atLeast(String what, double min, double got) {
        checks++;
        if (got < min) {
            failed++;
            System.out.println("FAIL " + what + ": want >= " + min + " got " + got);
        }
    }

    public static void main(String[] args) {
        Set<String> ids = new HashSet<>();
        for (ThemeColors.Preset p : ThemeColors.all()) {
            String n = p.id;
            checks++;
            if (!ids.add(n)) { failed++; System.out.println("FAIL duplicate id " + n); }
            atLeast(n + " accent text on light background", 4.5,
                    ThemeColors.contrast(p.lightAccent, 0xFFF5F6F8));
            atLeast(n + " white label on light accent", 4.5,
                    ThemeColors.contrast(0xFFFFFFFF, p.lightAccent));
            atLeast(n + " dark accent on black", 4.5,
                    ThemeColors.contrast(p.darkAccent, 0xFF000000));
            atLeast(n + " web accent on white", 4.5,
                    ThemeColors.contrast(p.webAccent, 0xFFFFFFFF));
            atLeast(n + " web accent on lavender", 4.5,
                    ThemeColors.contrast(p.webAccent, 0xFFEEF0F7));
            for (ThemeColors.Palette palette : new ThemeColors.Palette[]{ThemeColors.DAY, ThemeColors.NIGHT}) {
                int accent = palette == ThemeColors.DAY ? p.lightAccent : p.darkAccent;
                for (int background : new int[]{palette.base(), palette.card(), palette.control()}) {
                    for (int ink : new int[]{palette.ink(), palette.muted(), palette.good(), palette.warn(), palette.bad(), accent}) {
                        atLeast(n + " text " + Integer.toHexString(ink) + " on " + Integer.toHexString(background),
                                4.5, ThemeColors.contrast(ink, background));
                    }
                }
            }
            String hex = ThemeColors.webHex(p);
            checks++;
            if (!hex.matches("^#[0-9a-f]{6}$")) { failed++; System.out.println("FAIL webHex " + n + ": " + hex); }
        }
        eq("null id is editorial", "editorial", ThemeColors.byId(null).id);
        eq("unknown id is editorial", "editorial", ThemeColors.byId("x").id);
        eq("default id is editorial", ThemeColors.DEFAULT_ID, ThemeColors.byId(null).id);
        eq("known id", "teal", ThemeColors.byId("teal").id);
        eq("classic web hex", "#b0103f", ThemeColors.webHex(ThemeColors.byId("classic")));
        eq("list size", 10, ThemeColors.all().size());
        System.out.println(checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
