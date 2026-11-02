package com.fongmi.android.tv.api.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;

/** Only the credential/storage boundary is replaced; these are artificial account values. */
public final class UcAuthorization {
    private static UcAuthorization current;
    private final Path file;
    public static int writes;
    public static String cookie = "fixture-cookie=value";
    private final java.util.Map<String, String> saved = new java.util.HashMap<>();
    public static boolean failWrites;
    private UcAuthorization(Path file) { this.file = file; }
    public static void use(Path file) { current = new UcAuthorization(file); writes = 0; failWrites = false; }
    public record Session(String accountId, String cookie) { }
    public static UcAuthorization get() throws IOException { if (current == null) throw new IOException("UC fixture not authorized"); return current; }
    public static void clear() { current = null; }
    public String playbackCacheRevision() { return "fixture"; }
    public boolean authorized() { return current != null; }
    public Session session() throws IOException { return new Session("fixture-uc-account", cookie); }
    public void updateCookie(Session session, String value) { cookie = value; }
    public void invalid(String cookie) { throw new AssertionError("Fixture authorization unexpectedly invalidated"); }
    public JSONObject playbackCache() throws IOException {
        try { return Files.exists(file) ? new JSONObject(Files.readString(file)) : new JSONObject(); }
        catch (Exception error) { throw new IOException("fixture storage unreadable", error); }
    }
    public void playbackCache(JSONObject value, String revision) throws IOException { playbackCache(value); }
    public void playbackCache(JSONObject value) throws IOException {
        if (failWrites) throw new IOException("fixture disk full");
        Files.writeString(file, value.toString()); writes++;
    }
    public String savedFile(String account, String key) { return saved.getOrDefault(key, ""); }
    public void saveFile(String account, String key, String fid) { saved.put(key, fid); }
}
