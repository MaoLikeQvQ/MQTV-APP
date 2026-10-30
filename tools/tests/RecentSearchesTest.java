import com.fongmi.android.tv.search.RecentSearches;
import com.fongmi.android.tv.setting.Setting;
public class RecentSearchesTest {
    public static void main(String[] args) throws Exception {
        Setting.putKeyword("[\"旧搜索\"]");
        check(RecentSearches.list().getString(0).equals("旧搜索"));
        RecentSearches.add("  凡人修仙传  ");
        RecentSearches.add("旧搜索");
        check(RecentSearches.list().length() == 2);
        check(RecentSearches.list().getString(0).equals("旧搜索"));
        for (int i = 0; i < 12; i++) RecentSearches.add("关键词" + i);
        check(RecentSearches.list().length() == 10);
        check(RecentSearches.list().getString(0).equals("关键词11"));
        String stored = Setting.getKeyword();
        Setting.incognito = true;
        RecentSearches.add("不应记录");
        check(RecentSearches.list().length() == 0 && stored.equals(Setting.getKeyword()));
        Setting.incognito = false;
        check(RecentSearches.list().length() == 10);
        RecentSearches.clear();
        check(RecentSearches.list().length() == 0 && Setting.getKeyword().equals("[]"));
        System.out.println("PASS shared native storage, recent-first dedupe, 10-term bound, incognito and clear");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
}
