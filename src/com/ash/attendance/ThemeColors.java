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

    static final String DEFAULT_ID = "classic";

    private static final List<Preset> PRESETS = Collections.unmodifiableList(Arrays.asList(
            new Preset("classic", "Classic", 0xFF0967F4, 0xFFFFA048, 0xFFB0103F),
            new Preset("crimson", "Amrita crimson", 0xFFA50E3C, 0xFFFF6B8B, 0xFFA50E3C),
            new Preset("blue", "Blue", 0xFF0A5CD6, 0xFF4DA3FF, 0xFF0A5CD6),
            new Preset("orange", "Orange", 0xFFB93C0A, 0xFFFFA048, 0xFFB93C0A),
            new Preset("green", "Green", 0xFF1A7F37, 0xFF3FD47A, 0xFF197E36),
            new Preset("purple", "Purple", 0xFF6E40C9, 0xFFB392F0, 0xFF6E40C9),
            new Preset("teal", "Teal", 0xFF0F766E, 0xFF2DD4BF, 0xFF0F766E),
            new Preset("pink", "Pink", 0xFFC2185B, 0xFFFF6FA5, 0xFFC2185B),
            new Preset("graphite", "Graphite", 0xFF3A3F4B, 0xFFC9CDD6, 0xFF3A3F4B)));

    /** The preset with this id; null, blank or unknown ids give Classic. */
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
