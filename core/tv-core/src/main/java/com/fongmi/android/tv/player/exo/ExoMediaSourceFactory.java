package com.fongmi.android.tv.player.exo;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.libass.LibassPlaybackSession;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.preload.MediaSourceFactorySupplier;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.ts.TsExtractor;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.player.PlaybackPreset;
import com.fongmi.android.tv.player.media.MediaItemFactory.RequestContext;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;

import java.io.File;

import okhttp3.OkHttpClient;

public class ExoMediaSourceFactory implements MediaSource.Factory {

    private static StandaloneDatabaseProvider databaseProvider;
    private static Cache cache;

    private final DefaultMediaSourceFactory defaultMediaSourceFactory;
    private final LibassPlaybackSession libassPlaybackSession;

    private ExoMediaSourceFactory(LibassPlaybackSession libassPlaybackSession) {
        this.libassPlaybackSession = libassPlaybackSession;
        this.defaultMediaSourceFactory = new DefaultMediaSourceFactory(new DefaultDataSource.Factory(App.get()), createDefaultExtractorsFactory());
    }

    static MediaSourceFactorySupplier supplier(LibassPlaybackSession libassPlaybackSession) {
        return new MediaSourceFactorySupplier() {
            @NonNull
            @Override
            public MediaSourceFactorySupplier setCache(Cache cache) {
                return this;
            }

            @NonNull
            @Override
            public MediaSourceFactorySupplier setDataSourceFactory(DataSource.Factory dataSourceFactory) {
                return this;
            }

            @Override
            public MediaSource.Factory get() {
                return new ExoMediaSourceFactory(libassPlaybackSession);
            }
        };
    }

    static DataSource.Factory createUpstreamDataSourceFactory(MediaItem item) {
        RequestContext context = requestContext(item);
        OkHttpClient client = context == null || context.client() == null ? OkHttp.player()
                : OkHttp.forMedia(context.client(), item.localConfiguration.uri.toString());
        HttpDataSource.Factory factory = new OkHttpDataSource.Factory(client);
        factory.setDefaultRequestProperties(ExoUtil.extractHeaders(item));
        return new DefaultDataSource.Factory(App.get(), factory);
    }

    private static RequestContext requestContext(MediaItem item) {
        Object tag = item.localConfiguration == null ? null : item.localConfiguration.tag;
        return tag instanceof RequestContext context ? context : null;
    }

    static Cache cacheFor(MediaItem item) {
        RequestContext context = requestContext(item);
        if (context == null) return null;
        return new ScopedMediaCache(getCache(), context.cacheKey());
    }

    private static synchronized Cache getCache() {
        if (cache != null) return cache;
        File dir = Path.exoCache();
        return cache = new SimpleCache(dir, new LeastRecentlyUsedCacheEvictor(getMaxCacheSize(dir)), getDatabaseProvider());
    }

    private static StandaloneDatabaseProvider getDatabaseProvider() {
        if (databaseProvider == null) databaseProvider = new StandaloneDatabaseProvider(App.get());
        return databaseProvider;
    }

    private static long getMaxCacheSize(File dir) {
        long usedBytes = Path.size(dir);
        long availableBytes = Math.max(0, Path.available(dir));
        return PlaybackPreset.cacheBudget(usedBytes, availableBytes);
    }

    @NonNull
    @Override
    public MediaSource.Factory setDrmSessionManagerProvider(@NonNull DrmSessionManagerProvider drmSessionManagerProvider) {
        return this;
    }

    @NonNull
    @Override
    public MediaSource.Factory setLoadErrorHandlingPolicy(@NonNull LoadErrorHandlingPolicy loadErrorHandlingPolicy) {
        return this;
    }

    @NonNull
    @Override
    public @C.ContentType int[] getSupportedTypes() {
        return defaultMediaSourceFactory.getSupportedTypes();
    }

    @NonNull
    @Override
    public MediaSource createMediaSource(@NonNull MediaItem mediaItem) {
        // A preloaded episode must not mutate the request headers of the current item.
        DataSource.Factory upstream = createUpstreamDataSourceFactory(mediaItem);
        DataSource.Factory source = () -> {
            Cache scoped = cacheFor(mediaItem);
            if (scoped == null) return upstream.createDataSource();
            return new CacheDataSource.Factory()
                    .setCache(scoped)
                    .setUpstreamDataSourceFactory(upstream)
                    .setCacheWriteDataSinkFactory(null)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource();
        };
        if (!libassPlaybackSession.isAvailable()) {
            return new DefaultMediaSourceFactory(source, createDefaultExtractorsFactory()).createMediaSource(mediaItem);
        }
        LibassPlaybackSession.MediaComponents components = libassPlaybackSession.createMediaComponents(mediaItem, createDefaultExtractorsFactory());
        return new DefaultMediaSourceFactory(source, components.extractorsFactory).setSubtitleParserFactory(components.subtitleParserFactory).createMediaSource(mediaItem);
    }

    private static ExtractorsFactory createDefaultExtractorsFactory() {
        return new DefaultExtractorsFactory().setTsExtractorTimestampSearchBytes(TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 10);
    }

}
