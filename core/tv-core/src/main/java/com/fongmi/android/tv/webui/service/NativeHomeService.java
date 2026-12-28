package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.VodSubscriptions;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Use the chosen site's own categories. A partial feed need not implement four fixed channels. */
final class NativeHomeService {
    private final Map<String, String> types = new LinkedHashMap<>();
    private long revision = -1;
    private String siteKey = "";
    private Result metadata;

    private boolean current(Site site) {
        return revision == VodSubscriptions.revision() && siteKey.equals(site.getKey());
    }

    JSONArray channels() throws Exception {
        JSONArray result = new JSONArray();
        Site home = VodConfig.get().getHome();
        if (home.isEmpty()) return result;
        result.put(new JSONObject().put("id", "recommend").put("name", "推荐"));
        if (current(home)) {
            for (var type : types.entrySet())
                result.put(new JSONObject().put("id", "category:" + type.getKey()).put("name", type.getValue()));
        }
        return result;
    }

    JSONObject load(JSONObject params, NativeVideoMapper mapper) throws Exception {
        Site site = VodConfig.get().getHome();
        if (site.isEmpty()) throw new IllegalArgumentException("当前订阅暂无可用站点");
        String channel = NativeAppInput.text(params.opt("channel"), "channel", 1024);
        int page = params.has("page") ? NativeAppInput.integer(params.opt("page"), "page", 1, 10000) : 1;
        boolean refresh = params.has("refresh") && NativeAppInput.bool(params.opt("refresh"), "refresh");
        if (metadata == null || !current(site) || refresh) {
            long generation = VodSubscriptions.revision();
            Result fresh = SiteApi.homeContent(site);
            if (generation != VodSubscriptions.revision()) throw new IllegalArgumentException("订阅已切换");
            types.clear();
            for (var category : fresh.getTypes()) {
                if (!category.getTypeId().isBlank() && !category.getTypeName().isBlank())
                    types.put(category.getTypeId(), category.getTypeName());
            }
            metadata = fresh;
            revision = generation;
            siteKey = site.getKey();
        }
        boolean recommend = channel.equals("recommend");
        String category = recommend ? null : channel.startsWith("category:") ? channel.substring(9) : "";
        if (recommend && metadata.getList().isEmpty() && !types.isEmpty()) category = types.keySet().iterator().next();
        if (category != null && !types.containsKey(category)) throw new IllegalArgumentException("该分类已失效，请返回首页");
        Result content = category == null ? metadata : SiteApi.categoryContent(siteKey, category,
                Integer.toString(page), false, new HashMap<>());
        if (!current(site)) throw new IllegalArgumentException("订阅已切换");
        JSONArray videos = new JSONArray();
        for (var video : content.getList()) videos.put(mapper.video(video, siteKey));
        return new JSONObject().put("items", videos).put("channels", channels()).put("page", page)
                .put("pageCount", category == null ? 1 : content.getPageCount()).put("message", content.getMsg());
    }
}
