package com.fongmi.android.tv.api.config;

import com.github.catvod.crawler.Spider;
public final class VodConfig {
    private static final VodConfig INSTANCE = new VodConfig();
    private final java.util.Map<String, Site> sites = new java.util.HashMap<>();
    public static VodConfig get() { return INSTANCE; }
    public void register(String key, Spider spider) { sites.put(key, new Site(spider)); }
    public Site getSite(String key) { return sites.get(key); }
    public record Site(Spider spider) { public String getApi() { return "csp_Wogg"; } }
}
