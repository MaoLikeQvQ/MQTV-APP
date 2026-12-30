package com.fongmi.android.tv.ui.activity;

import android.view.View;
import android.view.ViewGroup;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Epg;
import com.fongmi.android.tv.bean.EpgData;
import com.fongmi.android.tv.databinding.ActivityLiveBinding;
import com.fongmi.android.tv.databinding.MqLiveTransportBinding;
import com.fongmi.android.tv.utils.Formatters;

import java.time.Instant;
import java.time.ZoneId;

final class LiveOverlay {
    private final ActivityLiveBinding binding;
    private final MqLiveTransportBinding bar;
    private boolean separateGuideButton;

    LiveOverlay(ActivityLiveBinding binding) {
        this.binding = binding;
        bar = binding.control.bar;
        binding.getRoot().addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) layout(r - l);
        });
    }

    void showDrawer(boolean visible) {
        PlaybackBar.animate(binding.recycler, visible, -.12f);
        layout(binding.getRoot().getWidth());
    }

    // Use the available window, including split screen and orientation changes.
    private void layout(int width) {
        if (width <= 0) return;
        float density = binding.getRoot().getResources().getDisplayMetrics().density;
        boolean compact = width < 720 * density;
        boolean open = binding.recycler.getVisibility() == View.VISIBLE;
        int panelWidth = Math.min(width, Math.max((int) (300 * density), Math.round(width * .38f)));
        ViewGroup.LayoutParams panel = binding.recycler.getLayoutParams();
        panel.width = panelWidth;
        binding.recycler.setLayoutParams(panel);
        ViewGroup.MarginLayoutParams bottom = (ViewGroup.MarginLayoutParams) binding.control.bottom.getLayoutParams();
        bottom.setMarginStart(open && !compact ? panelWidth : 0);
        binding.control.bottom.setLayoutParams(bottom);
        bar.channels.setVisibility(open ? View.GONE : View.VISIBLE);
        // Compact devices reach the guide through the Channels tab.
        separateGuideButton = !open && width >= 450 * density;
        bar.guide.setVisibility(separateGuideButton ? binding.tabs.guide.getVisibility() : View.GONE);
        bar.prev.setVisibility(width < 450 * density ? View.GONE : View.VISIBLE);
        bar.next.setVisibility(bar.prev.getVisibility());
        if (open) {
            if (compact) PlaybackBar.hide(binding.control.getRoot());
            else PlaybackBar.show(binding.control.getRoot());
        }
    }

    void selectTab(boolean guide) {
        binding.tabs.channels.setSelected(!guide);
        binding.tabs.guide.setSelected(guide);
        binding.channel.setVisibility(guide ? View.GONE : View.VISIBLE);
        binding.group.setVisibility(guide ? View.GONE : View.VISIBLE);
        binding.epgData.setVisibility(guide ? View.VISIBLE : View.GONE);
    }

    void showSettings(boolean visible) {
        binding.control.action.getRoot().setVisibility(visible ? View.VISIBLE : View.GONE);
        bar.settings.setSelected(visible);
    }

    boolean settingsVisible() {
        return binding.control.action.getRoot().getVisibility() == View.VISIBLE;
    }

    void setPlaying(boolean playing) {
        bar.play.setImageResource(playing ? androidx.media3.ui.R.drawable.exo_icon_pause : androidx.media3.ui.R.drawable.exo_icon_play);
        bar.play.setContentDescription(bar.play.getResources().getString(playing ? R.string.pause : R.string.play));
    }

    void setProgramme(Channel channel, Epg guide, EpgData replay, ZoneId zoneId, boolean liveStream) {
        EpgData current = guide == null ? null : guide.getCurrent();
        EpgData selected = replay == null ? current : replay;
        String title = selected == null ? "" : selected.getTitle();
        String station = channel == null ? "" : channel.getShow();
        bar.status.setText(replay == null ? R.string.mq_live_now : R.string.mq_live_replay);
        bar.station.setText(title.isEmpty() ? "" : station);
        bar.program.setText(title.isEmpty() ? station : title);
        int available = guide != null && !guide.getList().isEmpty() ? View.VISIBLE : View.GONE;
        binding.tabs.guide.setVisibility(available);
        bar.guide.setVisibility(separateGuideButton ? available : View.GONE);
        bar.returnLive.setVisibility(replay != null && current != null ? View.VISIBLE : View.GONE);

        // Only the actual media timeline is seekable. A broadcast programme shows wall-clock time.
        boolean timed = liveStream && replay == null && current != null && current.isValidRange();
        bar.timeline.setVisibility(timed ? View.VISIBLE : View.GONE);
        bar.seekContainer.setVisibility(liveStream && replay == null ? View.GONE : View.VISIBLE);
        bar.upNext.setText("");
        if (!timed) return;
        long start = current.getStartTime();
        long end = current.getEndTime();
        bar.startTime.setText(Formatters.TIME.format(Instant.ofEpochMilli(start).atZone(zoneId)));
        bar.endTime.setText(Formatters.TIME.format(Instant.ofEpochMilli(end).atZone(zoneId)));
        bar.elapsed.setProgress((int) ((System.currentTimeMillis() - start) * 1000d / (end - start)));
        int next = guide.getList().indexOf(current) + 1;
        if (next < guide.getList().size()) {
            EpgData program = guide.getList().get(next);
            if (program.isFuture()) bar.upNext.setText(Formatters.TIME.format(Instant.ofEpochMilli(program.getStartTime()).atZone(zoneId)) + "  " + program.getTitle());
        }
    }
}
