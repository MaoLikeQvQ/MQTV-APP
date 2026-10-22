package com.fongmi.android.tv.api.policy;

import java.util.regex.Pattern;

/** Categories excluded from the mobile movie resource pool. Matches metadata, never film titles. */
public final class SourcePolicy {
    private static final Pattern SOURCE = Pattern.compile(
            "哔哩|嗶哩|哔哔|嗶嗶|bilibili|bili|百度|baidu|apibdzy|夸克|夸氪|夸搜|夸社|夸父|quark|kuake|"
            + "网盘|網盤|云盘|雲盤|盘搜|盤搜|盘搜索|盤搜索|阿里|aliyun|alipan|天翼|tianyi|"
            + "玩偶|wogg|wogu|alist|pansou|pansearch|pan123|pan115|panali|panuc|panquark|pantianyi|panxunlei|panguangya|pan139|"
            + "mipanso|yiso|xiaozhitiao|小纸条|小紙條|紅果|红果|hongguo|hong_guo",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LINE = Pattern.compile(
            SOURCE.pattern() + "|迅雷|xunlei|光鸭|光鴨|移动云|移動雲|(?:^|[\\s·|┃｜_*.-])(?:uc|115|123|ali|189|139)(?:$|[\\s·|┃｜_*.-]|盘|盤|云|雲)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SHARE = Pattern.compile(
            "https?://(?:[^/]+\\.)?(?:pan\\.quark\\.cn|pan\\.baidu\\.com|alipan\\.com|aliyundrive\\.com|"
            + "drive\\.uc\\.cn|cloud\\.189\\.cn|caiyun\\.139\\.com|yun\\.139\\.com|115\\.com|115cdn\\.com|"
            + "123pan\\.com|123684\\.com|123865\\.com|pan\\.xunlei\\.com)(?:[/:?#]|$)", Pattern.CASE_INSENSITIVE);

    private static final Pattern SEARCH_CATEGORY = Pattern.compile("伦理|倫理|三级|三級|情色|理论|理論");

    private SourcePolicy() {}

    public static boolean blockedSearchCategory(String category) {
        return category != null && SEARCH_CATEGORY.matcher(category).find();
    }

    public static boolean allowedSource(String name, String key, String api) {
        return !blockedSource(name, key, api);
    }

    public static boolean blockedSource(String name, String key, String api) {
        return SOURCE.matcher(name + " " + key + " " + api).find();
    }

    public static boolean blockedLine(String name) { return LINE.matcher(name).find(); }

    public static boolean blockedShareUrl(String url) { return SHARE.matcher(url).find(); }
}
