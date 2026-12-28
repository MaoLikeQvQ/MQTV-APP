package com.fongmi.android.tv.ui;

import android.content.Context;
import android.content.res.Resources;
import android.os.Bundle;
import android.util.TypedValue;

import com.fongmi.android.tv.R;

import java.util.Locale;

/** The Android controls and the React surface read the same local theme definitions. */
public final class AppPalette {
    private static final String PREFS = "mqtv_appearance";
    private static final String KEY = "palette";

    private AppPalette() {}

    private static String selected(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
    }

    private static int lookup(Context context, String id, boolean fallback) {
        var entries = context.getResources().obtainTypedArray(R.array.mq_themes);
        try {
            for (int i = 0; i < entries.length(); i++) {
                int style = entries.getResourceId(i, 0);
                var theme = context.getResources().newTheme();
                theme.applyStyle(style, true);
                if (id.equals(value(theme, R.attr.mqId).string.toString())) return style;
            }
            if (fallback) return entries.getResourceId(0, 0);
            throw new IllegalArgumentException("此主题不可用");
        } finally {
            entries.recycle();
        }
    }

    public static void apply(Context context) {
        context.getTheme().applyStyle(lookup(context, selected(context), true), true);
    }

    public static void save(Context context, String id) {
        lookup(context, id, false);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id).apply();
    }

    private static TypedValue value(Resources.Theme theme, int attr) {
        TypedValue result = new TypedValue();
        if (!theme.resolveAttribute(attr, result, true)) throw new IllegalStateException("Missing theme attribute " + attr);
        return result;
    }

    public static int color(Context context, int attr) {
        return value(context.getTheme(), attr).data;
    }

    private static String hex(Resources.Theme theme, int attr) {
        return String.format(Locale.ROOT, "#%06X", value(theme, attr).data & 0xffffff);
    }

    public static Bundle props(Context context) {
        Bundle props = new Bundle();
        Bundle palettes = new Bundle();
        var entries = context.getResources().obtainTypedArray(R.array.mq_themes);
        try {
            for (int i = 0; i < entries.length(); i++) {
                var theme = context.getResources().newTheme();
                theme.applyStyle(entries.getResourceId(i, 0), true);
                var colors = new Bundle();
                colors.putString("name", value(theme, R.attr.mqLabel).string.toString());
                colors.putString("paper", hex(theme, R.attr.mqPaper));
                colors.putString("surface", hex(theme, R.attr.mqSurface));
                colors.putString("ink", hex(theme, R.attr.mqInk));
                colors.putString("faint", hex(theme, R.attr.mqFaint));
                colors.putString("accent", hex(theme, R.attr.mqAccent));
                colors.putString("onAccent", hex(theme, R.attr.mqOnAccent));
                colors.putString("soft", hex(theme, R.attr.mqSoft));
                colors.putString("line", hex(theme, R.attr.mqLine));
                colors.putString("danger", hex(theme, R.attr.mqDanger));
                colors.putString("focus", hex(theme, R.attr.mqFocus));
                colors.putString("onMedia", hex(theme, R.attr.mqOnMedia));
                colors.putString("shade", hex(theme, R.attr.mqShade));
                palettes.putBundle(value(theme, R.attr.mqId).string.toString(), colors);
            }
        } finally {
            entries.recycle();
        }
        props.putBundle("palettes", palettes);
        props.putString("themeId", value(context.getTheme(), R.attr.mqId).string.toString());
        return props;
    }
}
