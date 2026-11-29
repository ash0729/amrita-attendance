package com.ash.attendance;

final class UpdateReleaseTest {
    public static void main(String[] args) {
        assert UpdateRelease.newer("v2.0.1", "2.0");
        assert UpdateRelease.newer("v2.10", "2.9.20");
        assert !UpdateRelease.newer("v2.0", "2.0.0");
        assert !UpdateRelease.newer("v2.0", "2.0.1");
        String url = "https://github.com/ash0729/amrita-attendance/releases/download/v2.0.2/amrita-attendance.apk";
        assert UpdateRelease.fromAsset("v2.0.2", url, 1024, "sha256:" + "a".repeat(64)).version().equals("2.0.2");
        assert UpdateRelease.fromAsset("v2.0.2", url, 1024, "").size() == 1024;
        reject(() -> UpdateRelease.newer("../../test", "2.0"));
        reject(() -> UpdateRelease.fromAsset("v2.0.2", url.replace("github.com", "example.com"), 1024, ""));
        reject(() -> UpdateRelease.fromAsset("v2.0.3", url, 1024, ""));
        reject(() -> UpdateRelease.fromAsset("v2.0.2", url, 0, ""));
        reject(() -> UpdateRelease.fromAsset("v2.0.2", url, 1024, "sha256:bad"));
        UpdateRelease release = UpdateRelease.fromAsset("v2.0.2", url, 1024, "");
        assert release.matchesVersion("2.0.2");
        assert !release.matchesVersion("2.0.1");
        System.out.println("13 release checks passed");
    }

    private static void reject(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid release information was accepted");
    }
}
