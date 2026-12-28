package com.fongmi.android.tv.api.loader;

import com.fongmi.quickjs.crawler.Loader;
import com.github.catvod.crawler.Spider;

import java.util.Map;
import java.util.function.Function;

import dalvik.system.DexClassLoader;

public class JsLoader {
    private final SpiderCache spiders = new SpiderCache();
    private final Function<String, DexClassLoader> dex;
    private volatile Loader loader;
    private volatile String recent;

    public JsLoader() {
        this(BaseLoader.get()::dex);
    }

    JsLoader(Function<String, DexClassLoader> dex) {
        this.dex = dex;
    }

    private synchronized Loader runtime() {
        if (loader == null) loader = new Loader();
        return loader;
    }

    void retire() {
        spiders.retire();
    }

    public void clear() {
        spiders.clear();
        Loader current = loader;
        if (current != null) current.clear();
        recent = null;
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    public Spider getSpider(String key, String api, String ext, String jar) {
        return spiders.load(key, key, ext, () -> runtime().spider(api, dex.apply(jar)));
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        Spider spider = spiders.find(recent);
        return spider != null ? spider.proxy(params) : null;
    }
}
