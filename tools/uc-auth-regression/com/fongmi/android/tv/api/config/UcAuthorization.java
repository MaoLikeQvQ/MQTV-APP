package com.fongmi.android.tv.api.config;
public final class UcAuthorization {
    public static UcAuthorization get() { throw new AssertionError("Use mock account saver"); }
    public void personal(String cookie, String account, String name) { throw new AssertionError("No Android storage in mock"); }
}
