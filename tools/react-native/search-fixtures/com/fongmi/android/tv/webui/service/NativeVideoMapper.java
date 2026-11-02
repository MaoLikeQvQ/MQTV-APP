package com.fongmi.android.tv.webui.service;
import org.json.JSONObject;
import com.fongmi.android.tv.bean.Vod;
final class NativeVideoMapper {static boolean authorized=true; boolean searchVisible(JSONObject video){return authorized || !video.optBoolean("netdisk");}JSONObject video(Vod vod,String key)throws Exception{return new JSONObject().put("id",key+vod.id).put("title",vod.title).put("netdisk",vod.netdisk).put("vodId",vod.id);}}
