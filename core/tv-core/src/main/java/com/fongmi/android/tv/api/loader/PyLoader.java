package com.fongmi.android.tv.api.loader;

import com.fongmi.chaquo.Loader;
import com.github.catvod.crawler.Spider;

import java.util.Map;

public class PyLoader {
    private final SpiderCache spiders = new SpiderCache();
    private Loader loader;
    private volatile String recent;

    private synchronized Loader runtime() {
        if (loader == null) loader = new Loader();
        return loader;
    }

    void retire() {
        spiders.retire();
    }

    public void clear() {
        spiders.clear();
        recent = null;
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    public Spider getSpider(String key, String api, String ext) {
        return spiders.load(key, key, ext, () -> runtime().spider(api));
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        Spider spider = spiders.find(recent);
        return spider != null ? spider.proxy(params) : null;
    }
}
