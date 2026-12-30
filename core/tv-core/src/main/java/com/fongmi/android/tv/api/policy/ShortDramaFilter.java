package com.fongmi.android.tv.api.policy;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Vod;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Short dramas and restricted categories share a category tree scoped to one site. */
public final class ShortDramaFilter {
    private static final Pattern LABEL = Pattern.compile(
            "短漫?[剧劇]|微[剧劇]|[竖豎]屏[剧劇]|爽[剧劇]|(?:[AaＡａ][IiＩｉ]|人工智能)[\\s　·|┃｜_-]*(?:漫[剧劇]|动态漫|動態漫)");
    // A title such as 万物理论 is not a category label.
    private static final Pattern TITLE_MARKER = Pattern.compile(
            "(?:[伦倫]理|三[级級]|理[论論]|情色|成人)(?:片|电影|電影)|[【(（\\[](?:[伦倫]理|三[级級]|理[论論]|情色)[】)）\\]]");
    private static final Pattern OTHER_CONTENT = Pattern.compile(
            "电影|電影|电视剧|電視劇|[长長][剧劇]|动漫|動漫|综艺|綜藝|纪录片|紀錄片");
    // Search can run before this site's category tree is available.
    private static final Pattern SUBCATEGORY = Pattern.compile(
            "现代都市|現代都市|古装仙侠|古裝仙俠|穿越年代|年代穿越|言情总裁|言情總裁|重生民国|重生民國|脑洞悬疑|腦洞懸疑|女频恋爱|女頻戀愛");
    private static final Pattern COMPLETE = Pattern.compile("全集|全[0-9]+集|^完[结結]$");
    private record Categories(Set<String> ids, Set<String> names) {}
    private volatile Categories categories = new Categories(Set.of(), Set.of());

    public void update(Result home) {
        List<Class> types = home.getTypes();
        Set<String> ids = new HashSet<>(home.getHiddenCategoryIds());
        Set<String> names = new HashSet<>();
        boolean changed;
        do {
            changed = false;
            for (Class type : types) {
                if (!label(type.getTypeName()) && !ids.contains(type.getParentId())) continue;
                if (!type.getTypeName().isBlank()) names.add(type.getTypeName());
                String id = type.getTypeId();
                if (!id.isBlank() && !id.equals("0") && ids.add(id)) changed = true;
            }
        } while (changed);
        categories = new Categories(ids, names);
        home.setHiddenCategoryIds(List.copyOf(ids));
    }

    private static boolean label(String text) {
        return LABEL.matcher(text).find() || SourcePolicy.blockedSearchCategory(text);
    }

    private static boolean blocked(Categories types, Vod video) {
        String category = video.getTypeName();
        return types.ids.contains(video.getTypeId()) || types.ids.contains(video.getParentTypeId())
                || types.names.contains(category) || label(category) || label(video.getVodClass())
                || label(video.getRemarks()) || label(video.getTag())
                || LABEL.matcher(video.getName()).find() || TITLE_MARKER.matcher(video.getName()).find()
                || (SUBCATEGORY.matcher(category).matches() && COMPLETE.matcher(video.getRemarks()).find());
    }

    public Result filter(String siteName, Result result) {
        Categories types = categories;
        boolean dedicated = label(siteName) && !OTHER_CONTENT.matcher(siteName).find();
        result.setTypes(result.getTypes().stream().filter(type -> !dedicated
                && !types.ids.contains(type.getTypeId()) && !label(type.getTypeName())).collect(Collectors.toList()));
        result.setList(result.getList().stream().filter(video -> !dedicated && !blocked(types, video))
                .collect(Collectors.toList()));
        return result;
    }
}
