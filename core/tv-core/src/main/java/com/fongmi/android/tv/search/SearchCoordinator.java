package com.fongmi.android.tv.search;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** One cancellable search session; each completion is delivered separately in arrival order. */
public final class SearchCoordinator<S, R> implements AutoCloseable {

    public interface Cancellable {
        void cancel();
        default void timeout() { cancel(); }
    }

    public interface Listener<S, R> {
        void onResult(S source, R result);
        void onProgress(int finished, int total, int failed);
    }

    private final ExecutorService workers;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final Executor delivery;
    private final List<FutureTask<R>> tasks = new ArrayList<>();
    private volatile boolean closed;
    private int finished;
    private int failed;

    public SearchCoordinator(int concurrency, Executor delivery) {
        workers = Executors.newFixedThreadPool(concurrency);
        this.delivery = delivery;
    }

    public void start(List<S> sources, long timeoutMs, Function<S, Callable<R>> factory, Listener<S, R> listener) {
        listener.onProgress(0, sources.size(), 0);
        for (S source : sources) {
            Callable<R> request = factory.apply(source);
            java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean();
            FutureTask<R> task = new FutureTask<>(request) {
                @Override
                protected void done() {
                    if (isCancelled() && request instanceof Cancellable transport) {
                        if (timedOut.get()) transport.timeout();
                        else transport.cancel();
                    }
                    R value = null;
                    boolean error = false;
                    try {
                        value = get();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        error = true;
                    } catch (ExecutionException | CancellationException e) {
                        error = true;
                    }
                    complete(source, value, error, sources.size(), listener);
                }
            };
            tasks.add(task);
            workers.execute(() -> {
                if (closed) return;
                // Queue waiting does not consume a source's request timeout.
                java.util.concurrent.ScheduledFuture<?> deadline;
                try {
                    deadline = timer.schedule(() -> {
                        synchronized (SearchCoordinator.this) {
                            if (closed) return;
                            timedOut.set(true);
                            task.cancel(true);
                        }
                    }, timeoutMs, TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.RejectedExecutionException e) {
                    if (!closed) throw e;
                    return;
                }
                try {
                    task.run();
                } finally {
                    deadline.cancel(false);
                }
            });
        }
    }

    private synchronized void complete(S source, R value, boolean error, int total, Listener<S, R> listener) {
        if (closed) return;
        int done = ++finished;
        int errors = error ? ++failed : failed;
        delivery.execute(() -> {
            if (closed) return;
            if (!error && value != null) listener.onResult(source, value);
            listener.onProgress(done, total, errors);
        });
    }

    @Override
    public synchronized void close() {
        closed = true;
        tasks.forEach(task -> task.cancel(true));
        workers.shutdownNow();
        timer.shutdownNow();
        tasks.clear();
    }
}
