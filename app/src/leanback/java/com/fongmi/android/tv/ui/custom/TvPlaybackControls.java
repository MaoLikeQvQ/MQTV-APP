package com.fongmi.android.tv.ui.custom;

import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.media3.common.Player;
import androidx.media3.ui.DefaultTimeBar;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ViewControlVodBinding;
import com.fongmi.android.tv.setting.SpeedSetting;

/** Shared remote navigation and transport state for TV VOD and DLNA playback. */
public final class TvPlaybackControls {
    private final ViewControlVodBinding controls;
    private float previousVolume = 1f;

    public TvPlaybackControls(ViewControlVodBinding controls) {
        this.controls = controls;
        controls.title.setSelected(true);
        if (controls.seek.getTimeBar() instanceof DefaultTimeBar bar) {
            int accent = bar.getContext().getColor(R.color.mq_playback_accent);
            bar.setPlayedColor(accent);
            bar.setScrubberColor(accent);
            bar.setBufferedColor(0x70FFFFFF);
            bar.setUnplayedColor(0x3BFFFFFF);
            bar.setNextFocusUpId(R.id.options);
        }
    }

    public boolean inOptions() {
        return controls.action.getRoot().getVisibility() == View.VISIBLE;
    }

    public void showOptions(View focus) {
        controls.primary.setVisibility(View.INVISIBLE);
        View panel = controls.action.getRoot();
        panel.setVisibility(View.VISIBLE);
        panel.startAnimation(AnimationUtils.loadAnimation(panel.getContext(), R.anim.mq_vod_drawer_enter));
        focus.requestFocus();
    }

    public boolean closeOptions() {
        if (!inOptions()) return false;
        View panel = controls.action.getRoot();
        panel.startAnimation(AnimationUtils.loadAnimation(panel.getContext(), R.anim.mq_vod_drawer_exit));
        panel.setVisibility(View.GONE);
        controls.primary.setVisibility(View.VISIBLE);
        controls.options.requestFocus();
        return true;
    }

    public void show(Player player, View focus) {
        setPlaying(player.isPlaying());
        setVolumeState(player);
        controls.speed.setText(SpeedSetting.format(player.getPlaybackParameters().speed));
        if (focus == controls.action.opening || focus == controls.action.ending) {
            showOptions(focus);
            return;
        }
        controls.action.getRoot().setVisibility(View.GONE);
        controls.primary.setVisibility(View.VISIBLE);
        if (!focus.isShown() || !focus.requestFocus()) controls.play.requestFocus();
    }

    public void setPlaying(boolean playing) {
        controls.play.setImageResource(playing ? R.drawable.mq_vod_pause : R.drawable.mq_vod_play);
        controls.play.setContentDescription(controls.play.getContext().getString(playing ? R.string.pause : R.string.play));
    }

    public void toggleMute(Player player) {
        if (!hasVolume(player)) return;
        float level = player.getVolume();
        if (level > 0) previousVolume = level;
        player.setVolume(level > 0 ? 0 : previousVolume);
        setVolumeState(player);
    }

    private boolean hasVolume(Player player) {
        return player.isCommandAvailable(Player.COMMAND_GET_VOLUME) && player.isCommandAvailable(Player.COMMAND_SET_VOLUME);
    }

    private void setVolumeState(Player player) {
        boolean supported = hasVolume(player);
        controls.sound.setVisibility(supported ? View.VISIBLE : View.GONE);
        if (!supported) return;
        boolean muted = player.getVolume() == 0;
        controls.sound.setImageResource(muted ? R.drawable.mq_vod_muted : R.drawable.mq_vod_sound);
        controls.sound.setContentDescription(controls.sound.getContext().getString(muted ? R.string.mq_vod_unmute : R.string.mq_vod_mute));
    }
}
