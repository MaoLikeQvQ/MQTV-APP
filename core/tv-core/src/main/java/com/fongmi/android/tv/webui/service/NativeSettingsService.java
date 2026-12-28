package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.DanmakuSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.setting.SpeedSetting;
import com.github.catvod.utils.Prefers;
import org.json.JSONObject;
import java.util.Set;

final class NativeSettingsService {
    private static final String DISPLAY = "react_display_mode";
    static JSONObject get() throws Exception {
        return new JSONObject().put("incognito", Setting.isIncognito()).put("adblock", Setting.isAdblock())
                .put("autoUpdate", Setting.getUpdate()).put("displayMode", Prefers.getString(DISPLAY, "auto"))
                .put("autoNext", PlayerSetting.isAutoNext())
                .put("scale", PlayerSetting.getScale()).put("speed", SpeedSetting.getPlayback())
                .put("background", PlayerSetting.getBackground())
                .put("danmakuLoad",DanmakuSetting.isLoad()).put("danmakuShow",DanmakuSetting.isShow()).put("danmakuAuto",DanmakuSetting.isAuto())
                .put("danmakuTextScale",DanmakuSetting.getTextScale()).put("danmakuTransparency",DanmakuSetting.getTransparency()).put("danmakuTextBold",DanmakuSetting.isTextBold())
                .put("danmakuDurationMs",DanmakuSetting.getDurationMs())
                .put("danmakuFixedDurationMs",DanmakuSetting.getFixedDurationMs())
                .put("danmakuTimeOffsetMs",DanmakuSetting.getTimeOffsetMs())
                .put("danmakuMaxOnScreen",DanmakuSetting.getMaxOnScreen())
                .put("danmakuScrollAreaRatio",DanmakuSetting.getScrollAreaRatio())
                .put("danmakuMaxScrollLines",DanmakuSetting.getMaxScrollLines())
                .put("danmakuMaxTopLines",DanmakuSetting.getMaxTopLines())
                .put("danmakuMaxBottomLines",DanmakuSetting.getMaxBottomLines())
                .put("danmakuLineSpacing",DanmakuSetting.getLineSpacing())
                .put("danmakuScrollGapRatio",DanmakuSetting.getScrollGapRatio())
                .put("danmakuShowScroll",DanmakuSetting.isShowScroll())
                .put("danmakuShowTop",DanmakuSetting.isShowTop())
                .put("danmakuShowBottom",DanmakuSetting.isShowBottom());
    }
    static JSONObject set(JSONObject params) throws Exception {
        String key = NativeAppInput.text(params.opt("key"), "key", 64);
        Object value = params.opt("value");
        switch (key) {
            case "autoNext" -> PlayerSetting.putAutoNext(NativeAppInput.bool(value,key));
            case "danmakuLoad" -> DanmakuSetting.putLoad(NativeAppInput.bool(value,key));
            case "danmakuShow" -> DanmakuSetting.putShow(NativeAppInput.bool(value,key));
            case "danmakuAuto" -> DanmakuSetting.putAuto(NativeAppInput.bool(value,key));
            case "danmakuTextBold" -> DanmakuSetting.putTextBold(NativeAppInput.bool(value,key));
            case "danmakuTextScale" -> DanmakuSetting.putTextScale((float)NativeAppInput.number(value,key,.5,3));
            case "danmakuTransparency" -> DanmakuSetting.putTransparency((float)NativeAppInput.number(value,key,0,.9));
            case "danmakuDurationMs" -> DanmakuSetting.putDurationMs(NativeAppInput.integer(value,key,3000,15000));
            case "danmakuFixedDurationMs" -> DanmakuSetting.putFixedDurationMs(NativeAppInput.integer(value,key,2000,10000));
            case "danmakuTimeOffsetMs" -> DanmakuSetting.putTimeOffsetMs(NativeAppInput.integer(value,key,-300000,300000));
            case "danmakuMaxOnScreen" -> DanmakuSetting.putMaxOnScreen(NativeAppInput.integer(value,key,10,500));
            case "danmakuScrollAreaRatio" -> DanmakuSetting.putScrollAreaRatio((float)NativeAppInput.number(value,key,0.1,1));
            case "danmakuMaxScrollLines" -> DanmakuSetting.putMaxScrollLines(NativeAppInput.integer(value,key,0,20));
            case "danmakuMaxTopLines" -> DanmakuSetting.putMaxTopLines(NativeAppInput.integer(value,key,0,10));
            case "danmakuMaxBottomLines" -> DanmakuSetting.putMaxBottomLines(NativeAppInput.integer(value,key,0,10));
            case "danmakuLineSpacing" -> DanmakuSetting.putLineSpacing((float)NativeAppInput.number(value,key,1,2));
            case "danmakuScrollGapRatio" -> DanmakuSetting.putScrollGapRatio((float)NativeAppInput.number(value,key,0,5));
            case "danmakuShowScroll" -> DanmakuSetting.putShowScroll(NativeAppInput.bool(value,key));
            case "danmakuShowTop" -> DanmakuSetting.putShowTop(NativeAppInput.bool(value,key));
            case "danmakuShowBottom" -> DanmakuSetting.putShowBottom(NativeAppInput.bool(value,key));
            case "incognito" -> Setting.putIncognito(NativeAppInput.bool(value,key));
            case "adblock" -> Setting.putAdblock(NativeAppInput.bool(value,key));
            case "autoUpdate" -> Setting.putUpdate(NativeAppInput.bool(value,key));
            case "displayMode" -> {
                String mode=NativeAppInput.text(value,key,16);
                if (!Set.of("auto","phone","tablet","tv").contains(mode)) throw new IllegalArgumentException("Invalid displayMode");
                Prefers.put(DISPLAY,mode);
            }
            case "scale" -> PlayerSetting.putScale(NativeAppInput.integer(value,key,0,4));
            case "speed" -> SpeedSetting.putPlayback((float)NativeAppInput.number(value,key,.1,5));
            case "background" -> PlayerSetting.putBackground(NativeAppInput.integer(value,key,0,2));
            default -> throw new IllegalArgumentException("Unsupported setting: "+key);
        }
        return get();
    }
}
