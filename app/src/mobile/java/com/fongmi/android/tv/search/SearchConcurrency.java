package com.fongmi.android.tv.search;

/** Conservative per-search limits; network and plugin speed are not implied by CPU count. */
public final class SearchConcurrency {
    private SearchConcurrency() {}

    public static int select(int cores, long totalMb, long availableMb, long heapMb,
                             boolean lowRam, boolean lowMemory) {
        if (lowMemory) return 2;
        int memoryLimit = totalMb <= 2048 ? 4 : totalMb <= 4096 ? 8 : totalMb <= 6144 ? 12 : 16;
        int cpuLimit = Math.max(2, Math.min(16, Math.max(1, cores) * 2));
        int heapLimit = heapMb <= 128 ? 4 : heapMb <= 256 ? 8 : 16;
        int availableLimit = (int) Math.max(2, Math.min(16, availableMb / 128));
        int limit = Math.min(Math.min(memoryLimit, cpuLimit), Math.min(heapLimit, availableLimit));
        return lowRam ? Math.min(4, limit) : limit;
    }
}
