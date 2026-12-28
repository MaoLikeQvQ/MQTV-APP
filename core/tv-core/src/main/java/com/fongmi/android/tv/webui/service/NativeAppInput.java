package com.fongmi.android.tv.webui.service;

/** Strict values at the JS boundary; do not coerce strings into booleans or numbers. */
public final class NativeAppInput {
    private NativeAppInput() {}
    public static String text(Object value, String name, int maximum) {
        if (!(value instanceof String text) || text.isBlank() || text.length() > maximum || text.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Invalid " + name);
        return text;
    }
    /** Editable native preferences may be cleared; HTTP header values must remain on one line. */
    public static String editableText(Object value, String name, int maximum, boolean multiline) {
        if(!(value instanceof String text)||text.length()>maximum)throw new IllegalArgumentException("Invalid "+name);
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if((c<32||c==127)&&!(multiline&&(c=='\n'||c=='\r'||c=='\t')))
                throw new IllegalArgumentException("Invalid "+name);
        }
        return text;
    }
    public static boolean bool(Object value, String name) {
        if (!(value instanceof Boolean result)) throw new IllegalArgumentException("Invalid " + name);
        return result;
    }
    public static double number(Object value, String name, double minimum, double maximum) {
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Invalid " + name);
        double result = number.doubleValue();
        if (!Double.isFinite(result) || result < minimum || result > maximum) throw new IllegalArgumentException("Invalid " + name);
        return result;
    }
    public static int currentConfig(Object value, int current) {
        int cid=integer(value,"cid",0,Integer.MAX_VALUE);
        if(cid!=current)throw new IllegalArgumentException("影片所属配置已变化，请切换回原配置或重新搜索");
        return cid;
    }
    public static int integer(Object value, String name, int minimum, int maximum) {
        double result = number(value, name, minimum, maximum);
        if (result != Math.rint(result)) throw new IllegalArgumentException("Invalid " + name);
        return (int) result;
    }
}
