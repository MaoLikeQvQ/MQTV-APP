package com.fongmi.android.tv.setting;
public final class Setting {
    public static boolean incognito;
    private static String keywords = "";
    public static boolean isIncognito() { return incognito; }
    public static String getKeyword() { return keywords; }
    public static void putKeyword(String value) { keywords = value; }
}
