package com.fongmi.android.tv.model;

import com.fongmi.tv.core.TvCore;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.exception.ExtractException;
import com.github.catvod.utils.Trans;

import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;

public class SiteViewModel extends ViewModel {

    private final MutableLiveData<Result> result;
    private final MutableLiveData<Result> search;
    private final MutableLiveData<Result> action;

    private final ViewModelTaskRunner<TaskType> tasks;
    private final ViewModelSearchRunner searches;
    private long mobileHomeRequest;

    public SiteViewModel() {
        result = new MutableLiveData<>();
        search = new MutableLiveData<>();
        action = new MutableLiveData<>();
        tasks = new ViewModelTaskRunner<>(TaskType.class);
        searches = new ViewModelSearchRunner();
    }

    public LiveData<Result> getResult() {
        return result;
    }

    public LiveData<Result> getSearch() {
        return search;
    }

    public LiveData<Result> getAction() {
        return action;
    }

    public SiteViewModel init() {
        search.setValue(null);
        result.setValue(null);
        action.setValue(null);
        return this;
    }

    public void mobileHomeContent(String channel, String page, boolean refresh) {
        mobileHomeContent(channel, page, refresh, "");
    }

    public void mobileHomeContent(String channel, String page, boolean refresh, String animeCategory) {
        long request = ++mobileHomeRequest;
        tasks.execute(TaskType.RESULT, java.util.concurrent.TimeUnit.SECONDS.toMillis(120),
                () -> {
                    Result listing = com.fongmi.android.tv.api.config.MobileHomeFeed.page(channel, page, refresh, animeCategory);
                    Site site = listing.getVod().getSite();
                    return site == null ? listing : site.filterListing(listing);
                },
                value -> com.fongmi.android.tv.App.post(() -> {
                    if (request == mobileHomeRequest) result.setValue(value);
                }), error -> {
                    android.util.Log.w("MobileHomeFeed", "Home channel failed", error);
                    com.fongmi.android.tv.App.post(() -> {
                        if (request == mobileHomeRequest) result.setValue(Result.error(error.getMessage() == null ? "首页加载失败" : error.getMessage()));
                    });
                });
    }

    public void homeContent() {
        homeContent(false);
    }

    public void homeContent(boolean forceRefresh) {
        Site site = VodConfig.get().getHome();
        listing("home", site.getKey(), forceRefresh, () -> SiteApi.homeContent(site));
    }

    public void categoryContent(String key, String tid, String page, boolean filter, HashMap<String, String> extend) {
        categoryContent(key, tid, page, filter, extend, false);
    }

    public void categoryContent(String key, String tid, String page, boolean filter, HashMap<String, String> extend, boolean forceRefresh) {
        HashMap<String, String> filters = new HashMap<>(extend);
        String identity = "category:" + com.fongmi.android.tv.App.gson().toJson(List.of(tid, page, filter, new java.util.TreeMap<>(filters)));
        listing(identity, key, forceRefresh, () -> SiteApi.categoryContent(key, tid, page, filter, filters));
    }

    private void listing(String page, String siteKey, boolean forceRefresh, Callable<Result> request) {
        if (!"mobile".equals(TvCore.options().flavor())) {
            execute(TaskType.RESULT, result, request);
            return;
        }
        var context = com.fongmi.android.tv.api.config.SearchSources.context(siteKey);
        Site site = VodConfig.get().getSite(siteKey);
        String key = com.fongmi.android.tv.App.gson().toJson(List.of(
                VodConfig.getUrl(), siteKey, page,
                com.fongmi.android.tv.api.config.SearchSources.identity(site),
                com.github.catvod.utils.Crypto.md5(java.util.Objects.toString(context.getConfig().getJson(), ""))));
        tasks.execute(TaskType.RESULT, Constant.TIMEOUT_VOD, () -> {
            PageCache.Entry cached = PageCache.read(key);
            if (!forceRefresh && cached != null && cached.fresh()) return site.filterListing(cached.result());
            Result fetched = request.call();
            if (cached != null && fetched.getList().isEmpty() && fetched.getTypes().isEmpty()) {
                throw new java.io.IOException("Source returned an empty page");
            }
            PageCache.write(key, fetched);
            return fetched;
        }, result::postValue, error -> {
            PageCache.Entry cached = PageCache.read(key);
            if (cached != null) {
                result.postValue(site.filterListing(cached.result()));
                com.fongmi.android.tv.App.post(() -> TvCore.host().show(com.fongmi.android.tv.App.get().getString(com.fongmi.tv.core.R.string.phone_page_cache_fallback)));
            } else if (error instanceof ExtractException) result.postValue(Result.error(error.getMessage()));
            else result.postValue(Result.empty());
            android.util.Log.w("SiteViewModel", "Listing request failed", error);
        });
    }

    public void action(String key, String act) {
        execute(TaskType.ACTION, action, () -> SiteApi.action(key, act));
    }

    public void detailContent(String key, String id) {
        execute(TaskType.RESULT, result, () -> SiteApi.detailContent(key, id));
    }

    public void searchContent(Site site, String keyword, boolean quick, String page) {
        execute(TaskType.RESULT, result, SearchTask.create(site, keyword, quick, page));
    }

    public void searchContent(List<Site> sites, String keyword, boolean quick) {
        searches.start(sites, site -> SearchTask.create(site, keyword, quick), search::setValue);
    }

    private void execute(TaskType type, MutableLiveData<Result> liveData, Callable<Result> callable) {
        tasks.execute(type, Constant.TIMEOUT_VOD, callable, liveData::postValue, error -> {
            if (error instanceof ExtractException) liveData.postValue(Result.error(error.getMessage()));
            else liveData.postValue(Result.empty());
            error.printStackTrace();
        });
    }

    public void stopSearch() {
        searches.stop();
    }

    @Override
    protected void onCleared() {
        mobileHomeRequest++;
        stopSearch();
        tasks.cancelAll();
    }

    private record SearchTask(Site site, String keyword, boolean quick, String page) implements Callable<Result> {

        private static final String FIRST_PAGE = "1";

        SearchTask {
            keyword = Trans.t2s(keyword);
        }

        private static SearchTask create(Site site, String keyword, boolean quick) {
            return create(site, keyword, quick, FIRST_PAGE);
        }

        private static SearchTask create(Site site, String keyword, boolean quick, String page) {
            return new SearchTask(site, keyword, quick, page);
        }

        @Override
        public Result call() throws Exception {
            if (quick && !site.isQuickSearch()) return Result.empty();
            return SiteApi.searchContent(site, keyword, quick, page);
        }
    }

    private enum TaskType {RESULT, ACTION}
}
