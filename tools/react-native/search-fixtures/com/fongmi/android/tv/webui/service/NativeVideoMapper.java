package com.fongmi.android.tv.webui.service;
import org.json.JSONObject;
import com.fongmi.android.tv.bean.Vod;
final class NativeVideoMapper {JSONObject video(Vod vod,String key)throws Exception{return new JSONObject().put("id",key+vod.id).put("title",vod.title).put("netdisk",vod.netdisk).put("vodId",vod.id);}}
