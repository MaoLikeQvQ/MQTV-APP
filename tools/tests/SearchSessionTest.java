import com.fongmi.android.tv.search.SearchSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

public final class SearchSessionTest {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void await(BooleanSupplier ready, String message) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!ready.getAsBoolean() && System.nanoTime() < end) Thread.sleep(5);
        require(ready.getAsBoolean(), message);
    }

    private static final class Events implements SearchSession.Listener<Integer, Integer> {
        final Set<Integer> results = ConcurrentHashMap.newKeySet();
        volatile int finished;
        volatile int total;
        volatile int failed;
        volatile boolean discovering = true;
        final AtomicInteger terminal = new AtomicInteger();
        @Override public void onResult(Integer source, Integer result) {
            require(source.equals(result), "result source identity must be preserved");
            require(results.add(result), "result delivered twice");
        }
        @Override public void onProgress(int finished, int total, int failed, boolean discovering) {
            this.finished = finished;
            this.total = total;
            this.failed = failed;
            this.discovering = discovering;
            if (!discovering && finished == total) terminal.incrementAndGet();
        }
    }

    private static void allHundredSourcesRun() throws Exception {
        Events events = new Events();
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        CountDownLatch firstWave = new CountDownLatch(32);
        CountDownLatch release = new CountDownLatch(1);
        try (SearchSession<Integer, Integer> session = new SearchSession<>(32, 2000, Runnable::run, events)) {
            session.add(IntStream.range(0, 100).boxed().toList(), source -> () -> {
                int running = active.incrementAndGet();
                peak.accumulateAndGet(running, Math::max);
                firstWave.countDown();
                try { require(release.await(2, TimeUnit.SECONDS), "first wave stalled"); return source; }
                finally { active.decrementAndGet(); }
            });
            require(firstWave.await(2, TimeUnit.SECONDS), "must use all 32 worker slots");
            session.finishDiscovery();
            release.countDown();
            await(() -> events.terminal.get() == 1, "100 sources did not finish");
            require(events.total == 100 && events.finished == 100 && events.failed == 0, "all 100 must participate");
            require(events.results.size() == 100 && peak.get() == 32, "bounded parallelism or results lost");
        }
    }

    private static void discoveriesCanArriveAfterResults() throws Exception {
        Events events = new Events();
        try (SearchSession<Integer, Integer> session = new SearchSession<>(2, 1000, Runnable::run, events)) {
            session.add(List.of(1), source -> () -> source);
            await(() -> events.finished == 1, "initial source missing");
            require(events.discovering && events.terminal.get() == 0, "finished tasks must not finish discovery");
            session.add(List.of(2, 3), source -> () -> source);
            await(() -> events.finished == 3, "late sources missing");
            require(events.total == 3 && events.terminal.get() == 0, "dynamic total incorrect");
            session.finishDiscovery();
            session.finishDiscovery();
            require(events.terminal.get() == 1 && !events.discovering, "discovery must seal exactly once");
            boolean rejected = false;
            try { session.add(List.of(4), source -> () -> source); }
            catch (IllegalStateException expected) { rejected = true; }
            require(rejected, "sources added after seal must be rejected");
        }
        Events empty = new Events();
        try (SearchSession<Integer, Integer> session = new SearchSession<>(1, 1000, Runnable::run, empty)) {
            session.finishDiscovery();
            require(empty.total == 0 && empty.terminal.get() == 1, "empty discovery must finish");
        }
    }

    private static final class SlowRequest implements Callable<Integer>, SearchSession.Cancellable {
        final AtomicInteger canceled = new AtomicInteger();
        final AtomicInteger timedOut = new AtomicInteger();
        final CountDownLatch started = new CountDownLatch(1);
        @Override public Integer call() throws Exception {
            started.countDown();
            Thread.sleep(10000);
            return 1;
        }
        @Override public void cancel() { canceled.incrementAndGet(); }
        @Override public void timeout() { timedOut.incrementAndGet(); cancel(); }
    }

    private static void timeoutsAndQueueBudget() throws Exception {
        Events events = new Events();
        SlowRequest slow = new SlowRequest();
        try (SearchSession<Integer, Integer> session = new SearchSession<>(1, 80, Runnable::run, events)) {
            session.add(List.of(1, 2, 3), source -> source == 1 ? slow : () -> {
                Thread.sleep(45);
                return source;
            });
            session.finishDiscovery();
            await(() -> events.terminal.get() == 1, "timeout did not release queued requests");
            require(events.failed == 1 && slow.canceled.get() == 1 && slow.timedOut.get() == 1,
                    "timeout must signal timeout and cancel transport exactly once");
            require(events.results.equals(Set.of(2, 3)), "queue waiting consumed request timeout");
        }
    }

    private static void closeCancelsAndSuppressesDelivery() throws Exception {
        Events events = new Events();
        LinkedBlockingQueue<Runnable> pending = new LinkedBlockingQueue<>();
        Executor delivery = pending::add;
        SlowRequest slow = new SlowRequest();
        SlowRequest queued = new SlowRequest();
        SearchSession<Integer, Integer> session = new SearchSession<>(1, 1000, delivery, events);
        session.add(List.of(1, 2), source -> source == 1 ? slow : queued);
        require(slow.started.await(1, TimeUnit.SECONDS), "slow request not started");
        session.close();
        session.close();
        require(slow.canceled.get() == 1 && slow.timedOut.get() == 0,
                "close must cancel active transport once without classifying a timeout");
        require(queued.canceled.get() == 1 && queued.timedOut.get() == 0 && queued.started.getCount() == 1,
                "close must cancel queued transport without executing it");
        for (Runnable callback : new ArrayList<>(pending)) callback.run();
        session.add(List.of(3), source -> () -> source);
        session.finishDiscovery();
        require(events.results.isEmpty() && events.finished == 0 && events.total == 0,
                "closed session delivered stale result or progress");

        Events completed = new Events();
        pending.clear();
        try (SearchSession<Integer, Integer> finished = new SearchSession<>(1, 1000, delivery, completed)) {
            finished.add(List.of(1), source -> () -> source);
            finished.finishDiscovery();
            await(() -> pending.size() == 3, "result did not reach delivery queue");
            finished.close();
            for (Runnable callback : new ArrayList<>(pending)) callback.run();
            require(completed.results.isEmpty() && completed.total == 0,
                    "completed result queued before close must also be suppressed");
        }
    }

    public static void main(String[] args) throws Exception {
        allHundredSourcesRun();
        discoveriesCanArriveAfterResults();
        timeoutsAndQueueBudget();
        closeCancelsAndSuppressesDelivery();
        System.out.println("PASS: 100 sources, 32 concurrent workers, dynamic discovery, bounded timeouts, queue budget, close cancellation and stale delivery suppression");
    }
}
