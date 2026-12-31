package com.fongmi.android.tv.utils;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;

/** A cache hit requires the exact package advertised by the update service. */
public final class UpdateCache {
    private UpdateCache() {}

    public static boolean matches(File file, String hash, long size) {
        if (hash == null || !hash.matches("(?i)[0-9a-f]{64}") || size <= 0
                || !file.isFile() || file.length() != size) return false;
        try (FileInputStream input = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
            StringBuilder hex = new StringBuilder();
            for (byte value : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            return hex.toString().equalsIgnoreCase(hash);
        } catch (Exception error) {
            return false;
        }
    }
}
