package com.github.catvod.utils;

public final class Crypto {
    public static String md5(String value) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (Exception error) { throw new AssertionError(error); }
    }
}
