package com.ash.attendance;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Accent colour presets for the whole app. Pure Java so the contrast rules can run on the host (see test.sh).
 * light/dark are the accents used by the native screens; web is the accent sent to the AUMS pages.
 */
final class ThemeColors {
    private ThemeColors() { }

    static final class Preset {
        final String id;
        final String name;
        final int lightAccent;
        final int darkAccent;
        final int webAccent;

        Preset(String id, String name, int lightAccent, int darkAccent, int webAccent) {
            this.id = id;
            this.name = name;
            this.lightAccent = lightAccent;
            this.darkAccent = darkAccent;
            this.webAccent = webAccent;
        }
    }

    static final String DEFAULT_ID = "editorial";

    // Foreground accents and filled surfaces have different contrast requirements.
    record Palette(int base, int card, int control, int edge, int ink, int muted,
                   int good, int warn, int bad) {}
    static final Palette NIGHT = new Palette(0xFF0B0B0C, 0xFF19181A, 0xFF252326, 0xFF403B40,
            0xFFFAF9F7, 0xFFC0B9BE, 0xFF78DEAD, 0xFFFFCC76, 0xFFFF9393);
    static final Palette DAY = new Palette(0xFFFAF9F7, 0xFFFFFFFF, 0xFFF3F0EF, 0xFFDED9D8,
            0xFF19171A, 0xFF5F585C, 0xFF11633F, 0xFF824600, 0xFFA41F32);
    static final int PAPER = 0xFFFFFFFF;

    private static final List<Preset> PRESETS = Collections.unmodifiableList(Arrays.asList(
            new Preset(DEFAULT_ID, "Editorial Contrast", 0xFF8E1F3D, 0xFFFFA4B8, 0xFF8E1F3D),
            new Preset("classic", "Classic", 0xFF0755C7, 0xFFFFA048, 0xFFB0103F),
            new Preset("crimson", "Amrita crimson", 0xFFA50E3C, 0xFFFF6B8B, 0xFFA50E3C),
            new Preset("blue", "Blue", 0xFF0A51BF, 0xFF4DA3FF, 0xFF0A51BF),
            new Preset("orange", "Orange", 0xFFA43409, 0xFFFFA048, 0xFFA43409),
            new Preset("green", "Green", 0xFF116536, 0xFF3FD47A, 0xFF14662E),
            new Preset("purple", "Purple", 0xFF6E40C9, 0xFFB392F0, 0xFF6E40C9),
            new Preset("teal", "Teal", 0xFF0C625B, 0xFF2DD4BF, 0xFF0C625B),
            new Preset("pink", "Pink", 0xFFAD134D, 0xFFFF6FA5, 0xFFAD134D),
            new Preset("graphite", "Graphite", 0xFF3A3F4B, 0xFFC9CDD6, 0xFF3A3F4B)));

    /** The preset with this id; null, blank or unknown ids give Editorial Contrast. */
    static Preset byId(String id) {
        if (id != null) {
            for (Preset p : PRESETS) if (p.id.equals(id)) return p;
        }
        return PRESETS.get(0);
    }

    static List<Preset> all() {
        return PRESETS;
    }

    /** WCAG contrast ratio between two opaque ARGB colours, from 1 to 21. */
    static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** The web accent as "#rrggbb" in lower case, for the AUMS pages. */
    static String webHex(Preset p) {
        return String.format(Locale.ROOT, "#%06x", p.webAccent & 0xFFFFFF);
    }

    private static double luminance(int argb) {
        return 0.2126 * linear((argb >> 16) & 0xFF) + 0.7152 * linear((argb >> 8) & 0xFF) + 0.0722 * linear(argb & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
