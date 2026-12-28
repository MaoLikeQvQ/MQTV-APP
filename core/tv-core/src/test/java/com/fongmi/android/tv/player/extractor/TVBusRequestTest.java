package com.fongmi.android.tv.player.extractor;

import org.junit.Test;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TVBusRequestTest {
    private static final String READY = "{\"hls\":\"http://127.0.0.1:8902/current.m3u8\"}";

    @Test public void replacingChannelReleasesWaiterAndIgnoresDelayedCallbacks() throws Exception {
        TVBusRequest first = new TVBusRequest(10_000);
        CountDownLatch waiting = new CountDownLatch(1);
        FutureTask<String> task = new FutureTask<>(() -> {
            waiting.countDown();
            return first.awaitUrl();
        });
        Thread worker = new Thread(task);
        worker.start();
        try {
            assertTrue(waiting.await(2, TimeUnit.SECONDS));
            first.cancel();
            TVBusRequest second = new TVBusRequest(10_000);
            first.onPrepared("{\"hls\":\"stale\"}");
            first.onStop("{\"errno\":-3}");
            second.onPrepared(READY);
            assertEquals("http://127.0.0.1:8902/current.m3u8", second.awaitUrl());
            ExecutionException error = assertThrows(ExecutionException.class, () -> task.get(2, TimeUnit.SECONDS));
            assertTrue(error.getCause() instanceof CancellationException);
        } finally {
            task.cancel(true);
            worker.join(2_000);
        }
    }

    @Test public void firstTerminalEventWinsEvenBeforeWaitStarts() throws Exception {
        TVBusRequest failed = new TVBusRequest(10_000);
        failed.onStop("{\"errno\":-17}");
        failed.onPrepared(READY);
        assertEquals("-17", failed.awaitUrl());

        TVBusRequest ready = new TVBusRequest(10_000);
        ready.onPrepared(READY);
        ready.onStop("{\"errno\":\"-33\"}");
        ready.onQuit(null);
        assertEquals("http://127.0.0.1:8902/current.m3u8", ready.awaitUrl());
    }

    @Test public void incompleteNativeMessagesDoNotReplaceAValidResult() throws Exception {
        TVBusRequest request = new TVBusRequest(10_000);
        for (String payload : new String[]{null, "{", "[]", "{}", "{\"hls\":null}", "{\"hls\":[]}", "{\"hls\":false}", "{\"hls\":0}"}) {
            request.onPrepared(payload);
            request.onStop(payload);
        }
        request.onStop("{\"errno\":0}");
        request.onPrepared(READY);
        assertEquals("http://127.0.0.1:8902/current.m3u8", request.awaitUrl());
    }

    @Test public void missingCallbacksAndEarlyShutdownCannotWaitIndefinitely() throws Exception {
        TVBusRequest expired = new TVBusRequest(0);
        assertThrows(TimeoutException.class, expired::checkDeadline);
        assertThrows(TimeoutException.class, expired::awaitUrl);
        TVBusRequest stopped = new TVBusRequest(10_000);
        stopped.onQuit(null);
        assertEquals("", stopped.awaitUrl());
    }
}
