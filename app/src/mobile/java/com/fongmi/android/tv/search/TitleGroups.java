package com.fongmi.android.tv.search;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Stable first-arrival groups. Source-local IDs are never treated as global movie IDs. */
public final class TitleGroups<T> {

    public record Group<T>(String key, String title, List<T> sources) {}

    private final LinkedHashMap<String, LinkedHashMap<String, T>> groups = new LinkedHashMap<>();
    private final Function<T, String> name;
    private final Function<T, String> identity;

    public TitleGroups(Function<T, String> name, Function<T, String> identity) {
        this.name = name;
        this.identity = identity;
    }

    public static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}]+", " ").trim().toLowerCase(Locale.ROOT);
    }

    public static boolean matchesKeyword(String title, String keyword) {
        String query = normalize(keyword).replaceAll("[\\s\\p{Z}\\p{P}\\p{S}]+", "");
        return !query.isEmpty() && normalize(title).replaceAll("[\\s\\p{Z}\\p{P}\\p{S}]+", "").contains(query);
    }

    public static String titleKey(String name) {
        // CMS copies of this anime differ only by an optional closing wave separator.
        // Keep meaningful suffixes (season, movie commentary, language) in the identity.
        return normalize(name).replaceAll("[~〜]+$", "").trim();
    }

    public void addAll(List<T> items) {
        for (T item : items) {
            String key = titleKey(name.apply(item));
            if (key.isEmpty()) key = "\u0000" + identity.apply(item);
            groups.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).putIfAbsent(identity.apply(item), item);
        }
    }

    public List<Group<T>> snapshot() {
        List<Group<T>> result = new ArrayList<>();
        groups.forEach((key, items) -> {
            List<T> sources = new ArrayList<>(items.values());
            result.add(new Group<>(key, name.apply(sources.get(0)), sources));
        });
        return result;
    }
}
