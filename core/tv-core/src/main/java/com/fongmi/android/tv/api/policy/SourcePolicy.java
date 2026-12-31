package com.fongmi.android.tv.api.policy;

import java.util.regex.Pattern;

/** Categories excluded from the mobile movie resource pool. Netdisk sources and shares are allowed. */
public final class SourcePolicy {
    private static final Pattern SOURCE = Pattern.compile(
            "哔哩|嗶哩|哔哔|嗶嗶|bilibili|bili|apibdzy|紅果|红果|hongguo|hong_guo",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern RESTRICTED_CATEGORY = Pattern.compile(
            "[伦倫]理|三[级級]|情色|色情|理[论論]|成人(?:片|电影|電影|影片|专区|專區)|A片");

    private static final Pattern NETDISK = Pattern.compile(
            "网盘|雲盤|云盘|夸克|夸父|阿里|百度|天翼|迅雷|玩偶|quark|aliyundrive|alipan|wogg|wobg|yunpan|uc网盘|115网盘|123盘|123云",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SHARE = Pattern.compile(
            "https?://(?:pan\\.quark\\.cn|(?:www\\.)?aliyundrive\\.com|(?:www\\.)?alipan\\.com|pan\\.baidu\\.com|drive\\.uc\\.cn|cloud\\.189\\.cn|(?:www\\.)?123pan\\.com|(?:www\\.)?123684\\.com|(?:www\\.)?115\\.com|pan\\.xunlei\\.com)(?:[/:?#]|$)",
            Pattern.CASE_INSENSITIVE);

    public static boolean netdiskSource(String name, String key, String api) {
        return netdiskLine(name + " " + key + " " + api);
    }

    public static boolean netdiskLine(String value) {
        return value != null && (NETDISK.matcher(value).find() || value.matches("(?i)^(uc|115|123|ali|alipush|quarkpush)$"));
    }

    public static boolean netdiskShare(String value) {
        return value != null && SHARE.matcher(value).find();
    }

    private SourcePolicy() {}

    public static boolean blockedSearchCategory(String category) {
        return category != null && RESTRICTED_CATEGORY.matcher(category).find();
    }

    public static boolean allowedSource(String name, String key, String api) {
        return !blockedSource(name, key, api);
    }

    public static boolean blockedSource(String name, String key, String api) {
        return SOURCE.matcher(name + " " + key + " " + api).find();
    }

    public static boolean blockedLine(String name) { return SOURCE.matcher(name).find(); }

    public static boolean blockedShareUrl(String url) { return false; }
}
