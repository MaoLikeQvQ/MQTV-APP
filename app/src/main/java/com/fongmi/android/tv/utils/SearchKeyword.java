package com.fongmi.android.tv.utils;

import java.util.regex.Pattern;

public final class SearchKeyword {
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");

    private SearchKeyword() {}

    public static String normalize(String keyword) {
        return keyword == null ? "" : WHITESPACE.matcher(keyword).replaceAll("");
    }
}
