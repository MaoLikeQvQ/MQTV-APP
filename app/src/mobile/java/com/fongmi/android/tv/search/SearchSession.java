package com.fongmi.android.tv.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** Searches newly discovered sources without replacing the running session. */
public final class SearchSession<S, R> implements AutoCloseable {

    public interface Cancellable extends SearchCoordinator.Cancellable {
    }

    public interface Listener<S, R> {
        void onResult(S source, R result);
        void onProgress(int finished, int total, int failed, boolean discovering);
    }

    private final ExecutorService workers;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final Executor delivery;
    private final Listener<S, R> listener;
    private final long timeoutMs;
    private final List<FutureTask<R>> tasks = new ArrayList<>();
    private volatile boolean closed;
    private boolean discovering = true;
    private int total;
    private int finished;
    private int failed;

    public SearchSession(int concurrency, long timeoutMs, Executor delivery, Listener<S, R> listener) {
        if (concurrency < 1 || timeoutMs < 1) throw new IllegalArgumentException("Positive concurrency and timeout required");
        this.workers = Executors.newFixedThreadPool(concurrency);
        this.timeoutMs = timeoutMs;
        this.delivery = delivery;
        this.listener = listener;
    }

    public synchronized void add(List<S> sources, Function<S, Callable<R>> factory) {
        if (closed) return;
        if (!discovering) throw new IllegalStateException("Source discovery already finished");
        total += sources.size();
        progress();
        for (S source : sources) {
            if (closed) return;
            Callable<R> request;
            try {
                request = Objects.requireNonNull(factory.apply(source));
            } catch (RuntimeException e) {
                complete(source, null, true);
                continue;
            }
            java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean();
            FutureTask<R> task = new FutureTask<>(request) {
                @Override
                protected void done() {
                    try {
                        if (isCancelled() && request instanceof SearchCoordinator.Cancellable transport) {
                            if (timedOut.get()) transport.timeout();
                            else transport.cancel();
                        }
                    } finally {
                        R result = null;
                        boolean error = false;
                        try {
                            result = get();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            error = true;
                        } catch (ExecutionException | CancellationException e) {
                            error = true;
                        }
                        complete(source, result, error);
                    }
                }
            };
            tasks.add(task);
            workers.execute(() -> run(task, timedOut));
        }
    }

    private void run(FutureTask<R> task, java.util.concurrent.atomic.AtomicBoolean timedOut) {
        if (closed) return;
        java.util.concurrent.ScheduledFuture<?> deadline;
        try {
            // Only running requests consume their timeout; discovered sources may queue.
            deadline = timer.schedule(() -> {
                synchronized (SearchSession.this) {
                    if (closed) return;
                    timedOut.set(true);
                    task.cancel(true);
                }
            }, timeoutMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            if (!closed) throw e;
            return;
        }
        try {
            task.run();
        } finally {
            deadline.cancel(false);
        }
    }

    public synchronized void finishDiscovery() {
        if (closed || !discovering) return;
        discovering = false;
        progress();
    }

    private synchronized void complete(S source, R result, boolean error) {
        if (closed) return;
        finished++;
        if (error) failed++;
        int done = finished;
        int count = total;
        int errors = failed;
        boolean pendingDiscovery = discovering;
        delivery.execute(() -> {
            synchronized (SearchSession.this) {
                if (closed) return;
                if (!error && result != null) listener.onResult(source, result);
                if (closed) return;
                listener.onProgress(done, count, errors, pendingDiscovery);
            }
        });
    }

    private void progress() {
        int done = finished;
        int count = total;
        int errors = failed;
        boolean pendingDiscovery = discovering;
        delivery.execute(() -> {
            synchronized (SearchSession.this) {
                if (!closed) listener.onProgress(done, count, errors, pendingDiscovery);
            }
        });
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        tasks.forEach(task -> task.cancel(true));
        workers.shutdownNow();
        timer.shutdownNow();
        tasks.clear();
    }
}
