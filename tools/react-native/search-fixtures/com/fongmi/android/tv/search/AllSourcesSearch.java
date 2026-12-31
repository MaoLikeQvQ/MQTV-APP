package com.fongmi.android.tv.search;
import com.fongmi.android.tv.bean.*;
/** Controllable transport only; the production NativeSearchService is under test. */
public final class AllSourcesSearch implements AutoCloseable {
 public static volatile AllSourcesSearch latest;
 public static java.util.Map<Site,Result> saved = java.util.Map.of();
 public static int cacheReads;
 public final boolean refresh;
 public static java.util.Map<Site,Result> cached(String keyword){cacheReads++;return saved;}
 public final SearchSession.Listener<Site,Result> listener;
 public volatile boolean closed;
 public AllSourcesSearch(String keyword,boolean refresh,boolean suggest,SearchSession.Listener<Site,Result> listener){this.refresh=refresh;this.listener=listener;latest=this;}
 @Override public void close(){closed=true;}
}
