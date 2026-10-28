package com.fongmi.android.tv.search;
import com.fongmi.android.tv.bean.*;
/** Controllable transport only; the production NativeSearchService is under test. */
public final class AllSourcesSearch implements AutoCloseable {
 public static volatile AllSourcesSearch latest;
 public final SearchSession.Listener<Site,Result> listener;
 public volatile boolean closed;
 public AllSourcesSearch(String keyword,boolean refresh,SearchSession.Listener<Site,Result> listener){this.listener=listener;latest=this;}
 @Override public void close(){closed=true;}
}
