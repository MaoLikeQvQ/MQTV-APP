package com.fongmi.android.tv.api.config;

import java.io.IOException;
import java.util.regex.Pattern;

/** 按本机当前授权控制网盘来源和线路展示，不发出授权验证或刷新请求。 */
public final class NetdiskAccess {
    private static final Pattern QUARK = Pattern.compile("夸克|夸父|quark", Pattern.CASE_INSENSITIVE);
    private static final Pattern UC = Pattern.compile("(?i)(?<![a-z])uc(?![a-z])");

    private NetdiskAccess() {}

    public static boolean authorized(boolean uc) {
        try { return uc ? UcAuthorization.get().authorized() : QuarkAuthorization.get().authorized(); }
        catch (IOException error) { return false; }
    }

    /** 混合网盘站点允许任一已授权网盘参与，明确单一网盘的来源则要求对应授权。 */
    public static boolean sourceAllowed(String name, String key, String api) {
        String identity = name + " " + key + " " + api;
        if (identity.toLowerCase(java.util.Locale.ROOT).contains("wogg")) return authorized(false) || authorized(true);
        boolean quark = QUARK.matcher(identity).find(), uc = UC.matcher(identity).find();
        if (quark || uc) return (quark && authorized(false)) || (uc && authorized(true));
        if (com.fongmi.android.tv.api.policy.SourcePolicy.netdiskSource(name, key, api)) return authorized(false) || authorized(true);
        return true;
    }

    /** 明确标为夸克或 UC 的线路要求对应授权。 */
    public static boolean lineAllowed(String value) {
        return (!QUARK.matcher(value).find() || authorized(false))
                && (!UC.matcher(value).find() || authorized(true));
    }

    /** 分享仅按精确域名识别，避免普通媒体路径中的网盘字样影响直连播放。 */
    public static boolean episodeAllowed(String value) {
        if (value.startsWith("quark-native:")) return authorized(false);
        if (value.startsWith("uc-native:")) return authorized(true);
        try {
            String host = java.net.URI.create(value).getHost();
            if ("pan.quark.cn".equalsIgnoreCase(host)) return authorized(false);
            if ("drive.uc.cn".equalsIgnoreCase(host)) return authorized(true);
        } catch (IllegalArgumentException ignored) { /* 不透明插件选集由线路名判断。 */ }
        return true;
    }
}
