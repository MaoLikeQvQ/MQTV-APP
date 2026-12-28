package com.fongmi.tv.core;

/** Host options for isolated JVM tests. No Android application or real server is started. */
public final class TvCore {
    public record Options(String applicationId, int versionCode, String flavor, boolean debug, String appUpdateUrl) {
        public String versionName() { return "6.0.3"; }
    }

    public static Options options() {
        return new Options("tv.fixture", 603, System.getProperty("fixture.flavor", "mobile"), true,
                System.getProperty("fixture.update", ""));
    }

    public static Host host() {
        return new Host();
    }

    public static final class Host {
        public void startServer() {}
    }
}
