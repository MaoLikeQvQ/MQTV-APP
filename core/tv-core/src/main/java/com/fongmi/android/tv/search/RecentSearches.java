package com.fongmi.android.tv.search;

import com.fongmi.android.tv.setting.Setting;
import org.json.JSONArray;
import java.util.LinkedHashSet;

/** 与原生搜索页共用关键词存储，只记录提交的词，无痕模式不读取或新增。 */
public final class RecentSearches {
    private RecentSearches() {}

    public static synchronized JSONArray list() throws Exception {
        if (Setting.isIncognito()) return new JSONArray();
        String stored = Setting.getKeyword();
        JSONArray values = stored.isEmpty() ? new JSONArray() : new JSONArray(stored);
        LinkedHashSet<String> items = new LinkedHashSet<>();
        for (int i = 0; i < values.length() && items.size() < 10; i++) {
            String value = values.getString(i).trim();
            if (!value.isEmpty()) items.add(value);
        }
        return new JSONArray(items);
    }

    public static synchronized void add(String keyword) throws Exception {
        if (Setting.isIncognito() || keyword.trim().isEmpty()) return;
        JSONArray previous = list();
        JSONArray next = new JSONArray().put(keyword.trim());
        for (int i = 0; i < previous.length() && next.length() < 10; i++)
            if (!keyword.trim().equals(previous.getString(i))) next.put(previous.getString(i));
        Setting.putKeyword(next.toString());
    }

    public static synchronized JSONArray clear() {
        Setting.putKeyword("[]");
        return new JSONArray();
    }
}
