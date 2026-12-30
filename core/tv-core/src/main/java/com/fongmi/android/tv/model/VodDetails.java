package com.fongmi.android.tv.model;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.SearchSources;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.api.netdisk.WoggSpider;
import com.fongmi.android.tv.api.policy.SourcePolicy;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Sniffer;
import com.fongmi.tv.core.TvCore;

import java.util.Comparator;
import java.util.List;
import java.util.regex.PatternSyntaxException;

/** Share raw details between the cover, the opening request and the player, never their mutable selections. */
public final class VodDetails {
    private VodDetails() {}

    public record Loaded(Result result, long requestMs, boolean cached) {}

    static String identity(Site site, String id) {
        return "route-detail-v2:" + TvCore.options().flavor() + ":" + VodConfig.get().getConfig().getTime()
                + ":" + SearchSources.identity(site) + ":" + id;
    }

    private static boolean cacheable(Site site) {
        // Account-bound directories use their provider's own encrypted cache and file registry.
        return !Setting.isIncognito() && !site.isEmpty() && !WoggSpider.supports(site.getApi())
                && !SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi());
    }

    private static boolean usable(Result result, String id) {
        if (result.getList().isEmpty() || !id.equals(result.getVod().getId())) return false;
        var flags = result.getVod().getFlags();
        return !flags.isEmpty() && flags.stream().noneMatch(Flag::isNetdisk)
                && flags.stream().anyMatch(flag -> flag.getEpisodes().stream().anyMatch(ep -> !ep.getUrl().isBlank()));
    }

    public static Loaded cached(Site site, String id) {
        if (!cacheable(site)) return null;
        PageCache.Entry page = PageCache.read(identity(site, id));
        if (page == null || !page.fresh() || page.requestMs() < 0) return null;
        try {
            if (!usable(page.result(), id)) return null;
            return prepare(site, page.result(), page.requestMs(), true);
        } catch (RuntimeException corrupt) {
            return null;
        }
    }

    public static Loaded load(String key, String id) throws Exception {
        long generation = VodSubscriptions.revision();
        Site site = VodConfig.get().getSite(key);
        Loaded saved = cached(site, id);
        if (saved != null) return saved;
        boolean persist = cacheable(site);
        String identity = persist ? identity(site, id) : "";
        long start = android.os.SystemClock.elapsedRealtime();
        Result result = SiteApi.detailContent(key, id);
        long elapsed = android.os.SystemClock.elapsedRealtime() - start;
        if (generation != VodSubscriptions.revision()) throw new IllegalStateException("订阅已切换");
        if (persist && !Setting.isIncognito() && !Thread.currentThread().isInterrupted() && usable(result, id))
            PageCache.write(identity, result, elapsed);
        return prepare(site, result, elapsed, false);
    }

    // Apply the same policy to fresh and cached CMS details, before the UI creates episode IDs.
    private static Loaded prepare(Site site, Result result, long elapsed, boolean cached) {
        if ((site.getType() == 0 || site.getType() == 1) && site.getPlayUrl().isEmpty()
                && site.getClick().isEmpty() && !SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi())) {
            var lines = result.getVod().getFlags();
            if (lines.size() > 1 && lines.stream().noneMatch(Flag::isNetdisk)) {
                try {
                    preferDirect(site.getKey(), lines);
                } catch (PatternSyntaxException invalidRule) {
                    // A malformed subscription rule must not make the episode list unavailable.
                }
            }
        }
        return new Loaded(result, elapsed, cached);
    }

    private static void preferDirect(String key, List<Flag> lines) {
        var direct = lines.stream().filter(line -> !line.getEpisodes().isEmpty()
                && Sniffer.isVideoFormat(line.getEpisodes().get(0).getUrl(), key)).toList();
        if (direct.isEmpty()) return;
        var context = SearchSources.context(key);
        if (!context.supportsWebParsing()) {
            // Only omit a blocked web alternative when the direct line covers the entire episode list.
            var episodes = direct.get(0).getEpisodes();
            if (episodes.stream().allMatch(ep -> Sniffer.isVideoFormat(ep.getUrl(), key))) {
                var names = episodes.stream().map(Episode::getName).toList();
                lines.removeIf(line -> !direct.contains(line) && !context.getFlags().contains(line.getFlag())
                        && names.equals(line.getEpisodes().stream().map(Episode::getName).toList())
                        && line.getEpisodes().stream().allMatch(ep -> {
                            String url = ep.getUrl();
                            return (url.startsWith("https://") || url.startsWith("http://")) && !Sniffer.isVideoFormat(url, key);
                        }));
            }
        }
        lines.sort(Comparator.comparing(line -> !direct.contains(line)));
    }
}
