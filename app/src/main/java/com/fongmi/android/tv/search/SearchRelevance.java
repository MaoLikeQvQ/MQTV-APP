package com.fongmi.android.tv.search;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Version 1 title relevance; no query or title is persisted or uploaded. */
public final class SearchRelevance {
    private SearchRelevance() {}

    private static String words(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** NaN means insufficient title/query information, not an unrelated result. */
    public static double score(String keyword, String title) {
        String queryWords = words(keyword);
        String query = queryWords.replace(" ", "");
        String name = words(title).replace(" ", "");
        if (query.isEmpty() || name.isEmpty()) return Double.NaN;
        if (query.equals(name)) return 1;
        int length = query.codePointCount(0, query.length());
        if (name.contains(query)) return length == 1 ? 0.35 : 0.85 + 0.05 * length / name.codePointCount(0, name.length());
        if (length == 1) return 0;

        // Explicit word separators only: no dictionary or guessed Chinese word boundaries.
        String[] tokens = Arrays.stream(queryWords.split(" +")).distinct().toArray(String[]::new);
        double tokenScore = 0;
        if (tokens.length > 1) {
            int hits = 0;
            for (String token : tokens) if (name.contains(token)) hits++;
            tokenScore = hits == tokens.length ? 0.8 : 0.6 * hits / tokens.length;
        }

        // Bound quadratic work for malformed oversized titles. Exact/contains already used the full text.
        int[] q = query.codePoints().limit(256).toArray();
        int[] t = name.codePoints().limit(512).toArray();
        Map<Integer, Integer> available = new HashMap<>();
        for (int character : t) available.merge(character, 1, Integer::sum);
        int overlap = 0;
        for (int character : q) {
            int count = available.getOrDefault(character, 0);
            if (count > 0) { overlap++; available.put(character, count - 1); }
        }
        int[] ordered = new int[t.length + 1];
        int[] continuous = new int[t.length + 1];
        int longest = 0;
        for (int character : q) {
            int previous = 0;
            for (int j = 1; j <= t.length; j++) {
                int old = ordered[j];
                ordered[j] = character == t[j - 1] ? previous + 1 : Math.max(ordered[j], ordered[j - 1]);
                previous = old;
            }
            for (int j = t.length; j > 0; j--) {
                continuous[j] = character == t[j - 1] ? continuous[j - 1] + 1 : 0;
                longest = Math.max(longest, continuous[j]);
            }
        }
        double characterScore = 0.4 * (0.65 * overlap + 0.2 * ordered[t.length] + 0.15 * longest) / length;
        return Math.max(tokenScore, characterScore);
    }

    /** Original source order, weighted by 1/log2(rank+1); missing titles retain their original rank. */
    public static Double aggregate(String keyword, List<String> titles) {
        double sum = 0;
        double weights = 0;
        for (int i = 0; i < titles.size(); i++) {
            double value = score(keyword, titles.get(i));
            if (Double.isNaN(value)) continue;
            double weight = 1 / Math.log(i + 2);
            sum += value * weight;
            weights += weight;
        }
        return weights == 0 ? null : sum / weights;
    }
}
