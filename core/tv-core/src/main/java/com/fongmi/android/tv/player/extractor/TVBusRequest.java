package com.fongmi.android.tv.player.extractor;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** One terminal result per channel, including synchronous callbacks from TVCore.start(). */
class TVBusRequest {
    private final CompletableFuture<String> result = new CompletableFuture<>();
    private final long deadline;

    TVBusRequest(long timeoutMs) {
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
    }

    void checkDeadline() throws TimeoutException {
        if (deadline - System.nanoTime() <= 0) throw new TimeoutException();
    }

    String awaitUrl() throws InterruptedException, ExecutionException, TimeoutException {
        return result.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
    }

    void cancel() {
        result.cancel(false);
    }

    public void onPrepared(String payload) {
        if (result.isDone()) return;
        String url = field(payload, "hls");
        if (!url.isEmpty()) result.complete(url);
    }

    public void onStop(String payload) {
        if (result.isDone()) return;
        String errno = field(payload, "errno");
        if (errno.startsWith("-")) result.complete(errno);
    }

    public void onQuit(String payload) {
        result.complete("");
    }

    private static String field(String payload, String name) {
        if (payload == null) return "";
        try {
            JsonElement json = JsonParser.parseString(payload);
            if (!json.isJsonObject()) return "";
            JsonElement value = json.getAsJsonObject().get(name);
            if (value == null || !value.isJsonPrimitive()) return "";
            if (!value.getAsJsonPrimitive().isString()
                    && !("errno".equals(name) && value.getAsJsonPrimitive().isNumber())) return "";
            return value.getAsString().trim();
        } catch (JsonParseException malformed) {
            return "";
        }
    }
}
