package com.fongmi.android.tv;

import android.content.Context;
import android.app.LocaleManager;
import android.os.Build;
import android.os.LocaleList;
import android.content.res.Configuration;
import java.util.Locale;

/** The phone app uses Simplified Chinese independently of the device language. */
public class MobileApp extends App {
    public static Context chineseContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.SIMPLIFIED_CHINESE);
        return base.createConfigurationContext(config);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = getSystemService(LocaleManager.class);
            LocaleList chinese = LocaleList.forLanguageTags("zh-CN");
            if (!manager.getApplicationLocales().equals(chinese)) manager.setApplicationLocales(chinese);
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(chineseContext(base));
    }
}
