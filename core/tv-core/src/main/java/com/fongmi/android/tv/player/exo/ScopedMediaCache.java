package com.fongmi.android.tv.player.exo;

import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.ContentMetadataMutations;

import com.fongmi.android.tv.player.media.MediaCacheKey;

import java.io.File;
import java.util.HashSet;
import java.util.NavigableSet;
import java.util.Set;

/**
 * DiskPreloadManager constructs its own CacheDataSource and does not expose a CacheKeyFactory.
 * Translate at the shared cache boundary so progressive files, HLS segments and metadata
 * all use the same scoped keys during reads, writes and byte-range probes.
 */
final class ScopedMediaCache implements Cache {

    private final Cache cache;
    private final MediaCacheKey keys;

    ScopedMediaCache(Cache cache, MediaCacheKey keys) {
        this.cache = cache;
        this.keys = keys;
    }

    @Override
    public long getUid() {
        return cache.getUid();
    }

    @Override
    public void release() {
        // This item borrows the process-wide cache.
    }

    @Override
    public NavigableSet<CacheSpan> addListener(String key, Listener listener) {
        return cache.addListener(keys.resource(key), listener);
    }

    @Override
    public void removeListener(String key, Listener listener) {
        cache.removeListener(keys.resource(key), listener);
    }

    @Override
    public NavigableSet<CacheSpan> getCachedSpans(String key) {
        return cache.getCachedSpans(keys.resource(key));
    }

    @Override
    public Set<String> getKeys() {
        Set<String> result = new HashSet<>();
        for (String key : cache.getKeys()) if (keys.owns(key)) result.add(key);
        return result;
    }

    @Override
    public long getCacheSpace() {
        return cache.getCacheSpace();
    }

    @Override
    public CacheSpan startReadWrite(String key, long position, long length) throws InterruptedException, CacheException {
        return cache.startReadWrite(keys.resource(key), position, length);
    }

    @Override
    public CacheSpan startReadWriteNonBlocking(String key, long position, long length) throws CacheException {
        return cache.startReadWriteNonBlocking(keys.resource(key), position, length);
    }

    @Override
    public File startFile(String key, long position, long length) throws CacheException {
        return cache.startFile(keys.resource(key), position, length);
    }

    @Override
    public void commitFile(File file, long length) throws CacheException {
        cache.commitFile(file, length);
    }

    @Override
    public void releaseHoleSpan(CacheSpan holeSpan) {
        cache.releaseHoleSpan(holeSpan);
    }

    @Override
    public void removeResource(String key) {
        cache.removeResource(keys.resource(key));
    }

    @Override
    public void removeSpan(CacheSpan span) {
        if (keys.owns(span.key)) cache.removeSpan(span);
    }

    @Override
    public boolean isCached(String key, long position, long length) {
        return cache.isCached(keys.resource(key), position, length);
    }

    @Override
    public long getCachedLength(String key, long position, long length) {
        return cache.getCachedLength(keys.resource(key), position, length);
    }

    @Override
    public long getCachedBytes(String key, long position, long length) {
        return cache.getCachedBytes(keys.resource(key), position, length);
    }

    @Override
    public void applyContentMetadataMutations(String key, ContentMetadataMutations mutations) throws CacheException {
        cache.applyContentMetadataMutations(keys.resource(key), mutations);
    }

    @Override
    public ContentMetadata getContentMetadata(String key) {
        return cache.getContentMetadata(keys.resource(key));
    }
}
