package com.fongmi.android.tv.api.netdisk;

public final class QuarkMediaProxy {
    public static int starts;
    public static int stops;
    public QuarkMediaProxy(String target, String cookie) {
        if (!target.equals("https://media.invalid/fixture.mp4")) throw new AssertionError("Unexpected playback target");
    }
    public void start() { starts++; }
    public void stop() { stops++; }
    public String url() { return "http://127.0.0.1:1/fixture-media"; }
}
