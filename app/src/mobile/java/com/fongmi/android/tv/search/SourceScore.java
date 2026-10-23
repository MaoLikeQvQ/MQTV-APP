package com.fongmi.android.tv.search;

/** Search scheduling evidence only: playback quality is a separate measurement. */
public final class SourceScore {
    private double successRate = 0.8;
    private double latencyMs = 3000;
    private double relevanceRate = 0.5;
    private long successes;
    private long failures;
    private long elapsedTotalMs;
    private long returnedItems;
    private long matchedItems;

    public void observe(long elapsedMs, boolean success, int returned, int matched) {
        double alpha = 0.2;
        successRate += alpha * ((success ? 1 : 0) - successRate);
        elapsedTotalMs += Math.max(0, elapsedMs);
        if (success) {
            successes++;
            latencyMs += alpha * (Math.max(1, Math.min(15000, elapsedMs)) - latencyMs);
            int count = Math.max(0, returned);
            int hits = Math.max(0, Math.min(count, matched));
            returnedItems += count;
            matchedItems += hits;
            // A successful empty search does not demonstrate an irrelevant result.
            if (count > 0) relevanceRate += alpha * (hits / (double) count - relevanceRate);
        } else failures++;
    }

    public double value() {
        double samples = successes + failures;
        double confidence = samples / (samples + 5.0);
        double observed = 65 * successRate + 5 * (3000 / (3000 + latencyMs)) + 30 * relevanceRate;
        return confidence * observed + (1 - confidence) * 69.5;
    }

    public long successes() { return successes; }
    public long failures() { return failures; }
    public long elapsedTotalMs() { return elapsedTotalMs; }
    public long returnedItems() { return returnedItems; }
    public long matchedItems() { return matchedItems; }
}
