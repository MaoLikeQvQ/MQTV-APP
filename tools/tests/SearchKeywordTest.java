import com.fongmi.android.tv.utils.SearchKeyword;

public final class SearchKeywordTest {
    public static void main(String[] args) {
        check("庆余年", "  庆 余 年  ");
        check("庆余年", "\t庆\r\n余\t年\n");
        check("庆余年", "\u3000庆\u00a0余\u2003年\u202f");
        check("", " \t\r\n\u3000\u00a0");
        check("", "");
        check("", null);
        check("Re:从零开始2", "Re:从零开始2");
        System.out.println("PASS: search keyword whitespace removal and unchanged non-whitespace characters");
    }

    private static void check(String expected, String input) {
        if (!expected.equals(SearchKeyword.normalize(input))) {
            throw new AssertionError("Unexpected normalized search keyword");
        }
    }
}
