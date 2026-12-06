package com.ash.attendance;

import java.net.URI;
import java.util.Arrays;
import java.util.regex.Pattern;

record UpdateRelease(String version, URI apk, long size, String digest) {
    private static final String REPOSITORY = "ash0729/amrita-attendance";
    static final URI LATEST = URI.create("https://api.github.com/repos/" + REPOSITORY + "/releases/latest");
    static final String APK = "amrita-attendance.apk";
    private static final Pattern VERSION = Pattern.compile("v?[0-9]{1,9}(\\.[0-9]{1,9}){0,2}");

    static boolean newer(String tag, String installed) {
        int[] candidate = parts(tag);
        int[] current = parts(installed);
        for (int i = 0; i < candidate.length; i++) {
            if (candidate[i] != current[i]) return candidate[i] > current[i];
        }
        return false;
    }

    static UpdateRelease fromAsset(String tag, String url, long size, String digest) {
        requireVersion(tag);
        URI expected = URI.create("https://github.com/" + REPOSITORY + "/releases/download/" + tag + "/" + APK);
        if (!expected.equals(URI.create(url)) || size <= 0
                || (!digest.isEmpty() && !digest.matches("sha256:[0-9a-fA-F]{64}"))) {
            throw new IllegalArgumentException("Invalid APK information in the GitHub release");
        }
        return new UpdateRelease(tag.startsWith("v") ? tag.substring(1) : tag, expected, size, digest);
    }

    boolean matchesVersion(String name) {
        return name != null && VERSION.matcher(name).matches() && Arrays.equals(parts(version), parts(name));
    }

    private static int[] parts(String version) {
        requireVersion(version);
        String[] fields = version.replaceFirst("^v", "").split("\\.");
        int[] result = new int[3];
        for (int i = 0; i < fields.length; i++) result[i] = Integer.parseInt(fields[i]);
        return result;
    }

    private static void requireVersion(String version) {
        if (version == null || !VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("The app and release need a numeric version such as 2.0.1");
        }
    }
}
