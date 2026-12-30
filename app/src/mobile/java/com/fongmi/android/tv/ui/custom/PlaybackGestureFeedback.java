package com.fongmi.android.tv.ui.custom;

import android.view.View;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ViewPlaybackGestureBinding;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.setting.SpeedSetting;

/** One transient indicator shared by touch playback screens. */
public final class PlaybackGestureFeedback {
    private final ViewPlaybackGestureBinding binding;
    private long heldPlaybackId;
    private Float previousSpeed;

    public PlaybackGestureFeedback(ViewPlaybackGestureBinding binding) {
        this.binding = binding;
    }

    public void startSpeed(PlayerManager player) {
        if (previousSpeed != null || !player.isPlaying() || player.isLive()) return;
        previousSpeed = player.getSpeed();
        heldPlaybackId = player.getPlaybackId();
        float actual = player.setSpeed(SpeedSetting.LONG_PRESS);
        show(R.drawable.ic_widget_forward, SpeedSetting.formatValue(actual) + "×", false);
    }

    public void restoreSpeed(PlayerManager player) {
        if (previousSpeed == null) return;
        if (player != null && !player.isReleased() && heldPlaybackId == player.getPlaybackId()) {
            player.setSpeed(previousSpeed);
        }
        previousSpeed = null;
    }

    public void seek(long offset, String target) {
        show(offset > 0 ? R.drawable.ic_widget_forward : R.drawable.ic_widget_rewind, target, false);
    }

    public void brightness(int percent) {
        int icon = percent < 35 ? R.drawable.ic_widget_bright_low
                : percent < 70 ? R.drawable.ic_widget_bright_medium : R.drawable.ic_widget_bright_high;
        level(icon, percent);
    }

    public void volume(int percent) {
        int icon = percent < 35 ? R.drawable.ic_widget_volume_low
                : percent < 70 ? R.drawable.ic_widget_volume_medium : R.drawable.ic_widget_volume_high;
        level(icon, percent);
    }

    private void level(int icon, int percent) {
        binding.level.setProgress(percent);
        show(icon, percent + "%", true);
    }

    private void show(int icon, String text, boolean level) {
        View view = binding.getRoot();
        view.animate().cancel();
        view.setAlpha(1f);
        view.setVisibility(View.VISIBLE);
        binding.icon.setImageResource(icon);
        binding.level.setVisibility(level ? View.VISIBLE : View.GONE);
        binding.value.setText(text);
    }

    public void hide() {
        View view = binding.getRoot();
        if (view.getVisibility() != View.VISIBLE) return;
        view.animate().alpha(0f).setDuration(120).withEndAction(() -> view.setVisibility(View.GONE)).start();
    }
}
