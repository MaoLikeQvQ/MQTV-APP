package com.fongmi.android.tv.playback.vod;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.NetdiskAccess;
import com.fongmi.android.tv.search.TitleGroups;
import com.github.catvod.utils.Trans;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;

import java.util.ArrayList;
import java.util.List;

class VodFallbackPolicy {

    private final VodPlaybackController controller;
    private final VodPlaybackState state;
    private final VodPlaybackHost host;
    private final VodDataSource dataSource;

    VodFallbackPolicy(VodPlaybackController controller, VodPlaybackState state, VodPlaybackHost host, VodDataSource dataSource) {
        this.controller = controller;
        this.state = state;
        this.host = host;
        this.dataSource = dataSource;
    }

    void playbackError() {
        fallbackToNextLineOrSource();
    }

    void emptyFlag() {
        if (host.isSiteChangeable()) fallbackToNextLineOrSource();
        else host.renderEmptyDetail();
    }

    void emptyDetail() {
        fallbackToNextSource(false);
    }

    void manualSwitchSource() {
        state.allowSourceSwitch();
        fallbackToNextSource(true);
    }

    void search(String keyword, boolean autoFallback) {
        state.setSources(List.of());
        state.setSearchKeyword(keyword);
        state.setAutoFallback(autoFallback);
        state.setSelectFirstSource(autoFallback);
        host.onSearchStarted(keyword);
        List<Site> sites = getSearchableSites();
        if (autoFallback) {
            if (sites.isEmpty()) {
                host.renderEmptyDetail();
                return;
            }
            host.onDetailFallbackCancelled();
            host.onDetailFallbackScheduled();
        }
        dataSource.searchContent(sites, keyword, true);
    }

    void onSearchResult(Result result) {
        if (state.isAutoFallback() && state.hasExplicitSelection()) return;
        List<Vod> items = new ArrayList<>(state.getSources());
        for (Vod item : result.getList()) {
            if (mismatch(item) || items.stream().anyMatch(other -> identity(other).equals(identity(item)))) continue;
            items.add(item);
        }
        state.setSources(items);
        if (state.isSelectFirstSource() && state.hasSources()) nextSource();
        else host.renderSources(state.getSources());
        if (items.isEmpty()) return;
        host.onSearchResult();
    }

    private void fallbackToNextLineOrSource() {
        if (!host.isSiteChangeable()) return;
        if (fallbackToNextLine()) return;
        fallbackToNextSource(false);
    }

    private boolean fallbackToNextLine() {
        List<Flag> lines = state.getFlags();
        if (lines.isEmpty()) return false;
        int current = state.getFlagPosition();
        String prefix = "line:" + currentIdentity() + "\u0000";
        state.addFailedId(prefix + lines.get(current).getFlag());
        for (int i = 1; i < lines.size(); i++) {
            Flag flag = lines.get((current + i) % lines.size());
            if (state.hasFailedId(prefix + flag.getFlag()) || !controller.matchesFallbackEpisode(flag)) continue;
            host.showSwitchLine(flag);
            controller.fallbackFlag(flag);
            return true;
        }
        return false;
    }

    private void fallbackToNextSource(boolean force) {
        String title = host.getVodName();
        if (title.isBlank()) {
            host.renderEmptyDetail();
            return;
        }
        state.setSearchKeyword(title);
        state.setAutoFallback(true);
        state.getSources().removeIf(this::mismatch);
        if (!state.hasSources()) {
            for (Vod cached : host.cachedSources()) {
                Site site = cached.getSite();
                if (site != null && isPass(site) && !mismatch(cached)) state.getSources().add(cached);
            }
        }
        if (state.hasSources()) {
            nextSource();
            return;
        }
        // A later callback in this search may still supply a candidate. Never restart the fan-out.
        String searchId = "search:" + titleKey(title);
        if (!force && state.hasFailedId(searchId)) {
            state.setSelectFirstSource(true);
            host.onDetailFallbackCancelled();
            host.onDetailFallbackScheduled();
            return;
        }
        state.addFailedId(searchId);
        search(title, true);
    }

    private String currentIdentity() {
        return "source:" + host.getVodKey() + "\u0000" + host.getVodId();
    }

    private String identity(Vod item) {
        return "source:" + item.getSiteKey() + "\u0000" + item.getId();
    }

    private String titleKey(String value) {
        return TitleGroups.titleKey(Trans.t2s(value));
    }

    private void nextSource() {
        if (!state.hasSources()) return;
        Vod item = state.removeFirstSource();
        host.renderSources(state.getSources());
        host.showSwitchSource(item);
        state.addFailedId(currentIdentity());
        state.setSelectFirstSource(false);
        controller.fallbackSource(item);
    }

    private List<Site> getSearchableSites() {
        List<Site> sites = new ArrayList<>();
        for (Site site : VodConfig.get().getSites()) if (isPass(site)) sites.add(site);
        return sites;
    }

    private boolean isPass(Site item) {
        if (state.isAutoFallback() && !item.isChangeable()) return false;
        return item.isSearchable() && NetdiskAccess.sourceAllowed(item.getName(), item.getKey(), item.getApi());
    }

    private boolean mismatch(Vod item) {
        if (item.getId().isBlank() || currentIdentity().equals(identity(item)) || state.hasFailedId(identity(item))) return true;
        if (state.isAutoFallback()) return !titleKey(item.getName()).equals(titleKey(state.getSearchKeyword()));
        return !item.getName().contains(state.getSearchKeyword());
    }
}
