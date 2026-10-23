import com.fongmi.android.tv.search.SourceScore;

public final class SourceScoreTest {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        SourceScore fast = new SourceScore();
        SourceScore slow = new SourceScore();
        SourceScore failed = new SourceScore();
        SourceScore empty = new SourceScore();
        SourceScore irrelevant = new SourceScore();
        double prior = fast.value();
        fast.observe(100, true, 10, 10);
        require(Math.abs(fast.value() - prior) < 5, "A single sample must not dominate ordering");
        for (int i = 0; i < 20; i++) {
            fast.observe(100, true, 10, 10);
            slow.observe(12000, true, 10, 10);
            failed.observe(100, false, 0, 0);
            empty.observe(100, true, 0, 0);
            irrelevant.observe(100, true, 10, 0);
        }
        SourceScore quickUnrelated = new SourceScore();
        for (int i = 0; i < 20; i++) quickUnrelated.observe(100, true, 10, 0);
        require(slow.value() > quickUnrelated.value(), "Relevant results must outweigh a faster irrelevant list");
        require(fast.value() > slow.value(), "Consistently fast successful sources should start first");
        require(slow.value() > failed.value(), "Reliability must dominate a quick failure");
        require(empty.value() > irrelevant.value(), "Empty success must not be treated as irrelevant data");
        require(fast.value() > empty.value(), "Matched nonempty results are a small positive signal");
        require(empty.successes() == 20 && empty.failures() == 0, "Empty results remain successful requests");
        require(fast.returnedItems() == 210 && fast.matchedItems() == 210, "Raw evidence must remain separate");
        require(failed.failures() == 20 && failed.successes() == 0, "Transport failures must remain separate");
        require(failed.elapsedTotalMs() == 2000, "Raw duration includes failed requests");
        System.out.println("SourceScoreTest passed");
    }
}
