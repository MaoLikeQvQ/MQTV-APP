package com.fongmi.android.tv.api.policy;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShortDramaFilterTest {
    private static Class category(String id, String parent, String name) {
        return new Class() {
            @Override public String getTypeId() { return id; }
            @Override public String getParentId() { return parent; }
            @Override public String getTypeName() { return name; }
        };
    }

    private static Vod video(String name, String id, String parent, String type, String remark) {
        return video(name, id, parent, type, remark, "");
    }

    private static Vod video(String name, String id, String parent, String type, String remark, String genres) {
        return new Vod() {
            @Override public String getName() { return name; }
            @Override public String getTypeId() { return id; }
            @Override public String getParentTypeId() { return parent; }
            @Override public String getTypeName() { return type; }
            @Override public String getRemarks() { return remark; }
            @Override public String getVodClass() { return genres; }
            @Override public String getTag() { return ""; }
        };
    }

    private static Result listing(Vod... items) {
        Result result = new Result();
        result.setList(List.of(items));
        return result;
    }

    @Test public void removesDescendantsAndKeepsIdsLocalToTheirSource() {
        Site site = new Site() { @Override public String getName() { return "综合"; } };
        Result home = listing(video("甲", "84", "", "", ""), video("乙", "85", "38", "", ""),
                video("普通剧", "1", "0", "电视剧", "全集完结"));
        home.setTypes(List.of(category("84", "46", "热播"), category("46", "38", "现代都市"),
                category("38", "0", "短剧"), category("1", "0", "电视剧")));
        site.filterHome(home);
        assertEquals(List.of("电视剧"), home.getTypes().stream().map(Class::getTypeName).toList());
        assertEquals(List.of("普通剧"), home.getList().stream().map(Vod::getName).toList());
        Vod next = video("另一部", "46", "", "", "");
        assertTrue(site.filterListing(listing(next)).getList().isEmpty());
        assertTrue(SiteApi.filterSearchResult(site, listing(next)).getList().isEmpty());
        assertEquals(1, new ShortDramaFilter().filter("其他站", listing(next)).getList().size());
    }

    @Test public void removesRestrictedChannelsAndTheirVideosFromEveryListing() {
        Site site = new Site() { @Override public String getName() { return "综合"; } };
        Result home = listing(video("甲", "8", "", "", ""), video("乙", "9", "7", "", ""),
                video("万物理论", "1", "", "剧情片", "正片"));
        home.setTypes(List.of(category("8", "7", "专区"), category("7", "0", "伦理片"),
                category("1", "0", "剧情片"), category("2", "0", "歐美倫理"),
                category("3", "0", "理论片"), category("4", "0", "成人片")));
        site.filterHome(home);
        assertEquals(List.of("剧情片"), home.getTypes().stream().map(Class::getTypeName).toList());
        assertEquals(List.of("万物理论"), home.getList().stream().map(Vod::getName).toList());
        Vod child = video("丙", "8", "", "", "");
        assertTrue(site.filterListing(listing(child)).getList().isEmpty());
        Site restarted = new Site() { @Override public String getName() { return "综合"; } };
        restarted.filterHome(home);
        assertTrue(restarted.filterListing(listing(child)).getList().isEmpty());
        assertEquals(1, new ShortDramaFilter().filter("其他站", listing(child)).getList().size());
    }

    @Test public void filtersRestrictedMetadataBeforeCategoriesLoad() {
        Result feed = listing(video("甲", "", "", "港台三級", ""), video("乙", "", "", "电影", "伦理"),
                video("丙【伦理片】", "", "", "电影", ""), video("丁", "", "", "爱情片", "正片"),
                video("戊", "", "", "电影", "", "剧情,情色"));
        new ShortDramaFilter().filter("综合", feed);
        assertEquals(List.of("丁"), feed.getList().stream().map(Vod::getName).toList());
    }

    @Test public void filtersColdSearchAndOldCacheWithoutHidingOrdinaryAnime() {
        Site site = new Site() { @Override public String getName() { return "混合源"; } };
        Result result = listing(video("雾色沦陷", "", "", "现代都市", "全集完结"),
                video("嫡女成凰：对手竟是我自己第二季", "", "", "古装仙侠", "全集完结"),
                video("彪悍亲娘灾荒年带飞全家", "", "", "穿越年代", "全集完结"),
                video("与他隐婚的第三年", "", "", "现代都市", "全集完结"),
                video("议亲那天，我笑着谢了嫡姐", "", "", "古装仙侠", "全集完结"),
                video("归来后雪洗前尘", "", "", "现代都市", "全集完结"),
                video("蔷薇知时节", "", "", "AI漫剧", "全集完结"),
                video("作品（ai 漫劇）", "", "", "", ""),
                video("普通动画", "", "", "国产动漫", "全集完结"),
                video("租借女友", "", "", "日本动漫", "第12集"),
                video("普通短片", "", "", "短片", "完结"));
        SiteApi.filterSearchResult(site, result);
        assertEquals(List.of("普通动画", "租借女友", "普通短片"), result.getList().stream().map(Vod::getName).toList());
    }

    @Test public void filtersDedicatedSourcesEvenWithoutItemMetadata() {
        for (String name : List.of("🎭短剧 · 小盒子", "❤️AI┃短漫剧", "精選短劇")) {
            Result feed = listing(video("无分类作品", "", "", "", ""));
            assertTrue(new ShortDramaFilter().filter(name, feed).getList().isEmpty());
        }
    }

    @Test public void mixedSourceNamesDoNotHideRegularVideos() {
        Result feed = listing(video("电影", "1", "", "动作片", "正片"),
                video("短剧作品", "2", "", "短剧", "全集"));
        new ShortDramaFilter().filter("电影 · 电视剧 · 短剧", feed);
        assertEquals(List.of("电影"), feed.getList().stream().map(Vod::getName).toList());
    }
}
