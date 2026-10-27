import com.fongmi.android.tv.search.SearchRelevance;
import java.util.Arrays;
import java.util.List;

public final class SearchRelevanceTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        require(SearchRelevance.score("ＡＢＣ：第一季", "abc 第一季") == 1, "normalize width, case and separators");
        double exact = SearchRelevance.score("流浪地球", "流浪地球");
        double contains = SearchRelevance.score("流浪地球", "流浪地球2");
        double words = SearchRelevance.score("地球 流浪", "流浪地球");
        double characters = SearchRelevance.score("流浪地球", "流星浪花地心球赛");
        require(exact > contains && contains > words && words > characters && characters > 0,
                "exact > contains > reordered words > scattered characters");
        require(characters <= 0.4, "character matches remain weak evidence");
        require(SearchRelevance.score("流浪地球", "地球流浪") > SearchRelevance.score("流浪地球", "球地浪流"),
                "ordered and continuous matches outweigh reversed characters");
        require(SearchRelevance.score("流浪 地球 火星", "流浪与地球") > SearchRelevance.score("流浪 地球 火星", "流浪人生"),
                "partial word coverage increases relevance");
        require(SearchRelevance.score("哈哈哈哈", "哈") <= 0.1, "one character cannot satisfy repeated query characters");
        require(SearchRelevance.score("地", "流浪地球") <= 0.4, "single-character contains is conservative");
        require(SearchRelevance.score("流浪地球", "爱情公寓") == 0, "unrelated title has zero relevance");
        require(Double.isNaN(SearchRelevance.score("---", "流浪地球")), "empty normalized query is unknown");
        require(SearchRelevance.aggregate("流浪地球", Arrays.asList(null, "")) == null, "missing titles are unknown");
        require(SearchRelevance.aggregate("流浪地球", List.of()) == null, "empty results are unknown");
        double first = SearchRelevance.aggregate("流浪地球", List.of("流浪地球", "爱情公寓"));
        double last = SearchRelevance.aggregate("流浪地球", List.of("爱情公寓", "流浪地球"));
        require(first > last && first < 1 && last > 0, "original result rank weights relevance");
        require(SearchRelevance.aggregate("流浪地球", List.of("爱情公寓")) == 0, "known unrelated is distinct from unknown");
        for (String query : List.of("流浪地球", "哈哈哈哈", "地球 流浪", "a b", "地"))
            for (String title : List.of("流浪地球", "哈哈", "ＡＢＣ", "流星地心", "b a", "地")) {
                double score = SearchRelevance.score(query, title);
                require(score >= 0 && score <= 1, "all measured scores stay within protocol bounds");
            }
        System.out.println("PASS: tiered relevance, normalization, partial words, character order/coverage, repeated characters, unknowns, rank weighting");
    }
}
