import com.fongmi.android.tv.search.SearchCoordinator;
import com.fongmi.android.tv.search.TitleGroups;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

public class MobileSearchTest {
    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    record Video(String site, String id, String name) {}

    public static void main(String[] args) throws Exception {
        grouping();
        streamingAndConcurrency();
        burstAndFailures();
        timeoutStartsWhenRunning();
        cancelQueuedDelivery();
        System.out.println("PASS: grouping, streaming, concurrency limit, 200-result burst, failures, timeout, cancellation");
    }

    static void grouping() {
        TitleGroups<Video> groups = new TitleGroups<>(Video::name, v -> v.site() + "\0" + v.id());
        Video a = new Video("A", "1", "  ＡＢＣ　 第一季  ");
        Video b = new Video("B", "1", "abc 第一季");
        groups.addAll(List.of(a, new Video("A", "2", "第二部"), b, a,
                new Video("C", "1", "ABC 第二季"), new Video("A", "3", ""), new Video("B", "3", "")));
        var result = groups.snapshot();
        require(result.size() == 5, "same titles group; seasons and nameless records stay separate");
        require(result.get(0).sources().equals(List.of(a, b)), "global identity must include source, duplicate omitted");
        require(result.get(1).title().equals("第二部"), "first-arrival order preserved");
        groups.addAll(List.of(new Video("D", "8", "abc 第一季")));
        require(result.get(0).sources().size() == 2, "old UI snapshot remains immutable from further arrivals");
    }

    static void streamingAndConcurrency() throws Exception {
        ExecutorService delivery = Executors.newSingleThreadExecutor();
        CountDownLatch first = new CountDownLatch(1), all = new CountDownLatch(1), releaseSlow = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger(), maximum = new AtomicInteger();
        List<Integer> received = new CopyOnWriteArrayList<>();
        try (SearchCoordinator<Integer, Integer> search = new SearchCoordinator<>(3, delivery)) {
            search.start(IntStream.range(0, 12).boxed().toList(), 3000, source -> () -> {
                int now = running.incrementAndGet(); maximum.accumulateAndGet(now, Math::max);
                try {
                    if (source == 0) releaseSlow.await();
                    return source;
                } finally { running.decrementAndGet(); }
            }, new SearchCoordinator.Listener<>() {
                public void onResult(Integer source, Integer result) { received.add(result); first.countDown(); }
                public void onProgress(int done, int total, int failed) { if (done == total) all.countDown(); }
            });
            require(first.await(2, TimeUnit.SECONDS), "fast source displayed while slow source pending");
            require(!received.contains(0), "must not wait for first submitted slow source");
            releaseSlow.countDown();
            require(all.await(3, TimeUnit.SECONDS), "all sources completed");
            require(received.size() == 12 && maximum.get() <= 3, "no loss and concurrency bounded");
        } finally { releaseSlow.countDown(); delivery.shutdownNow(); }
    }

    static void burstAndFailures() throws Exception {
        ExecutorService delivery = Executors.newSingleThreadExecutor();
        CountDownLatch all = new CountDownLatch(1); AtomicInteger count = new AtomicInteger(), failures = new AtomicInteger();
        try (SearchCoordinator<Integer, Integer> search = new SearchCoordinator<>(6, delivery)) {
            search.start(IntStream.range(0, 201).boxed().toList(), 1000, s -> () -> {
                if (s == 200) throw new IllegalStateException("source failed");
                return s;
            }, new SearchCoordinator.Listener<>() {
                public void onResult(Integer source, Integer result) { count.incrementAndGet(); }
                public void onProgress(int done, int total, int failed) { failures.set(failed); if (done == total) all.countDown(); }
            });
            require(all.await(5, TimeUnit.SECONDS), "burst completed");
            require(count.get() == 200 && failures.get() == 1, "burst results are not coalesced; errors counted");
        } finally { delivery.shutdownNow(); }
    }

    static void timeoutStartsWhenRunning() throws Exception {
        CountDownLatch all = new CountDownLatch(1); AtomicInteger count = new AtomicInteger(), failures = new AtomicInteger(), canceled = new AtomicInteger();
        class Hung implements Callable<Integer>, SearchCoordinator.Cancellable {
            public Integer call() throws Exception { Thread.sleep(10000); return 0; }
            public void cancel() { canceled.incrementAndGet(); }
        }
        try (SearchCoordinator<Integer, Integer> search = new SearchCoordinator<>(1, Runnable::run)) {
            search.start(List.of(0, 1, 2), 600, s -> s == 0 ? new Hung() : () -> { Thread.sleep(120); return s; }, new SearchCoordinator.Listener<>() {
                public void onResult(Integer source, Integer result) { count.incrementAndGet(); }
                public void onProgress(int done, int total, int failed) { failures.set(failed); if (done == total) all.countDown(); }
            });
            require(all.await(3, TimeUnit.SECONDS), "timeout does not block later queued work");
            require(count.get() == 2 && failures.get() == 1 && canceled.get() == 1, "timeout cancels transport; queue wait excluded: results=" + count.get() + ", failed=" + failures.get() + ", canceled=" + canceled.get());
        }
    }

    static void cancelQueuedDelivery() throws Exception {
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>(); AtomicInteger count = new AtomicInteger();
        SearchCoordinator<Integer, Integer> search = new SearchCoordinator<>(1, queue::add);
        search.start(List.of(1), 1000, s -> () -> s, new SearchCoordinator.Listener<>() {
            public void onResult(Integer source, Integer result) { count.incrementAndGet(); }
            public void onProgress(int done, int total, int failed) {}
        });
        Runnable queued = queue.poll(2, TimeUnit.SECONDS);
        require(queued != null, "delivery queued");
        search.close(); queued.run();
        require(count.get() == 0, "leaving/replacing search suppresses already queued results");
    }
}
