package com.fongmi.android.tv.webui.service;

import com.fongmi.tv.core.TvCore;

import com.bumptech.glide.load.model.GlideUrl;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.ImgUtil;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** UI DTOs deliberately omit original source API, extension, cookie and playback headers. */
final class NativeVideoMapper {
    private final Map<String, NativeAppService.ImageRequest> images = new LinkedHashMap<>();
    private final Map<String,String> imageTokens = new LinkedHashMap<>();
    synchronized NativeAppService.ImageRequest image(String token) { return images.get(token); }
    synchronized String originalPicture(String proxy) {
        final String prefix="https://appassets.androidplatform.net/native-image/";
        if(proxy==null||!proxy.startsWith(prefix))return "";
        String token=proxy.substring(prefix.length());
        return imageTokens.entrySet().stream().filter(entry->entry.getValue().equals(token)).map(Map.Entry::getKey).findFirst().orElse("");
    }
    synchronized void clear() { images.clear(); imageTokens.clear(); }
    private synchronized String picture(String original) {
        if (original == null || original.isEmpty()) return "";
        String token=imageTokens.get(original);
        if (token == null) {
            Object model=ImgUtil.getUrl(original);
            if (model == null) return "";
            NativeAppService.ImageRequest request;
            if (model instanceof GlideUrl url) request=new NativeAppService.ImageRequest(url.toStringUrl(),Map.copyOf(url.getHeaders()));
            else if (model instanceof String data && data.startsWith("data:image/")) request=new NativeAppService.ImageRequest(data,Map.of());
            else return "";
            token=UUID.randomUUID().toString();
            images.put(token,request); imageTokens.put(original,token);
            if (imageTokens.size()>4096) {
                String oldest=imageTokens.keySet().iterator().next();
                images.remove(imageTokens.remove(oldest));
            }
        }
        return "https://appassets.androidplatform.net/native-image/"+token;
    }
    private JSONObject video(String siteKey,String vodId,String title,String picture,String remark,String subtitle) throws Exception {
        return new JSONObject().put("id",siteKey+"\u0000"+vodId).put("siteKey",siteKey).put("vodId",vodId)
                .put("title",title).put("pic",picture(picture)).put("remark",remark).put("subtitle",subtitle);
    }
    JSONObject video(Vod item,String fallback) throws Exception {
        String key=item.getSiteKey().isEmpty()?fallback:item.getSiteKey();
        return video(key,item.getId(),item.getName(),item.getPic(),item.getRemarks(),item.getSiteName())
                .put("typeName", item.getTypeName()).put("year", item.getYear()).put("area", item.getArea())
                .put("director", item.getDirector()).put("actor", item.getActor())
                .put("content",android.text.Html.fromHtml(item.getContent(),android.text.Html.FROM_HTML_MODE_LEGACY).toString())
                .put("cid",com.fongmi.android.tv.api.config.VodConfig.getCid())
                .put("netdisk", netdisk(key));
    }
    private boolean netdisk(String key) {
        var site = com.fongmi.android.tv.api.config.VodConfig.get().getSite(key);
        return com.fongmi.android.tv.api.policy.SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi());
    }
    /** 每次生成搜索快照都读取当前授权，避免旧搜索结果在退出授权后仍暴露网盘来源。 */
    boolean searchVisible(JSONObject video) {
        var site = com.fongmi.android.tv.api.config.VodConfig.get().getSite(video.optString("siteKey"));
        if (!"mobile".equals(TvCore.options().flavor())
                && !com.fongmi.android.tv.api.netdisk.WoggSpider.supports(site.getApi())) return true;
        return com.fongmi.android.tv.api.config.NetdiskAccess.sourceAllowed(site.getName(), site.getKey(), site.getApi());
    }
    JSONObject video(History item) throws Exception {
        return video(item.getSiteKey(),item.getVodId(),item.getVodName(),item.getVodPic(),item.getVodRemarks(),item.getSiteName())
                .put("watchedAt",item.getCreateTime())
                .put("key",item.getKey()).put("cid",item.getCid()).put("positionMs",Math.max(0,item.getPosition())).put("durationMs",Math.max(0,item.getDuration()));
    }
    JSONObject video(Keep item) throws Exception {
        return video(item.getSiteKey(),item.getVodId(),item.getVodName(),item.getVodPic(),"",item.getSiteName())
                .put("key",item.getKey()).put("cid",item.getCid());
    }
}
