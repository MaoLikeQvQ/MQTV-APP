package com.fongmi.android.tv.api.loader;

import static com.fongmi.android.tv.bean.Channel.EPG_DATE;

import android.util.Log;

import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Epg;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.Response;

/** A channel change retires both the network call and any result still being parsed. */
public final class EpgLoader {
    private static final String TAG = "EpgLoader";
    private static final long REQUEST_NANOS = TimeUnit.MILLISECONDS.toNanos(Constant.TIMEOUT_EPG - 500);
    // A remote catchup-days value must not turn a guide refresh into an unbounded request loop.
    private static final int MAX_HISTORY_DAYS = 31;

    private final Channel channel;
    private final ZoneId zoneId;
    private final LocalDate today;
    private final String source;
    private final int line;
    private volatile boolean cancelled;
    private Call call;

    public EpgLoader(Channel channel, ZoneId zoneId) {
        this.channel = channel;
        this.zoneId = zoneId;
        this.today = LocalDate.now(zoneId);
        this.source = channel.getEpg();
        this.line = channel.getIndex();
    }

    public boolean matches(Channel item, ZoneId zoneId) {
        return channel == item && line == item.getIndex() && source.equals(item.getEpg())
                && this.zoneId.equals(zoneId) && today.equals(LocalDate.now(zoneId));
    }

    public synchronized void cancel() {
        cancelled = true;
        if (call != null) call.cancel();
    }

    public Epg getGuide() {
        return channel.getGuide(zoneId);
    }

    public Epg load() {
        load(null);
        return getGuide().selected();
    }

    public void load(Runnable onUpdate) {
        if (!source.startsWith("http") || !active()) return;
        long deadline = System.nanoTime() + REQUEST_NANOS * (onUpdate == null ? 1 : 3);
        if (!source.contains(EPG_DATE)) {
            loadDay(today, false, deadline, onUpdate);
            return;
        }
        int history = Math.min(MAX_HISTORY_DAYS, channel.getEpgHistoryDays());
        loadDay(today, true, deadline, onUpdate);
        loadDay(today.minusDays(1), true, deadline, onUpdate);
        loadDay(today.plusDays(1), true, deadline, onUpdate);
        for (int offset = 2; offset <= history && active(); offset++) {
            loadDay(today.minusDays(offset), true, deadline, onUpdate);
        }
    }

    private void loadDay(LocalDate day, boolean dated, long deadline, Runnable onUpdate) {
        if (!active() || deadline - System.nanoTime() <= 0) return;
        String date = day.toString();
        if (channel.getDataList().stream().anyMatch(epg -> epg.equal(date))) return;
        String response = read(source.replace(EPG_DATE, date), deadline);
        if (!active() || response.isEmpty()) return;
        List<Epg> days = Epg.parseDays(response, channel.getTvgId(), date, zoneId);
        if (save(days, dated, date) && onUpdate != null && active()) onUpdate.run();
    }

    private synchronized boolean save(List<Epg> days, boolean dated, String date) {
        if (days.isEmpty() || !active()) return false;
        if (!dated && days.get(0).isXml()) {
            channel.setXmlData(days, false);
            return true;
        }
        for (Epg epg : days) {
            if (epg.getDate().isEmpty() || (dated && !epg.equal(date))) continue;
            channel.setData(epg);
            return true;
        }
        return false;
    }

    private boolean active() {
        return !cancelled && !Thread.currentThread().isInterrupted() && matches(channel, zoneId);
    }

    private String read(String url, long deadline) {
        try {
            Request request = new Request.Builder().url(url).build();
            Call current = channel.getEpgNetwork().client().newCall(request);
            current.timeout().deadlineNanoTime(Math.min(deadline, System.nanoTime() + REQUEST_NANOS));
            synchronized (this) {
                if (!active()) return "";
                call = current;
            }
            try (Response response = current.execute()) {
                if (response.isSuccessful() && response.body() != null) return response.body().string();
                Log.w(TAG, "EPG HTTP " + response.code());
            }
        } catch (IOException | IllegalArgumentException e) {
            if (active()) Log.w(TAG, "EPG request failed (" + e.getClass().getSimpleName() + ")");
        } finally {
            synchronized (this) {
                call = null;
            }
        }
        return "";
    }
}
