import com.fongmi.android.tv.search.SearchConcurrency;

public class SearchConcurrencyTest {
    private static void check(int actual, int expected) {
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        check(SearchConcurrency.select(8, 8192, 4096, 512, false, true), 2);
        check(SearchConcurrency.select(8, 8192, 4096, 512, true, false), 4);
        check(SearchConcurrency.select(2, 2048, 1024, 128, false, false), 4);
        check(SearchConcurrency.select(8, 8192, 4096, 256, false, false), 8);
        check(SearchConcurrency.select(8, 8192, 4096, 512, false, false), 16);
        check(SearchConcurrency.select(8, 8192, 256, 512, false, false), 2);
        check(SearchConcurrency.select(0, 0, 0, 0, false, false), 2);
        System.out.println("PASS: low memory, low RAM, CPU, total/available memory and heap limits");
    }
}
