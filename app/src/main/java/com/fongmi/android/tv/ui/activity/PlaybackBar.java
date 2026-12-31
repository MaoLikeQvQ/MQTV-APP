package com.fongmi.android.tv.ui.activity;

import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.TranslateAnimation;

final class PlaybackBar {
    static final long IDLE_MS = 1500;

    private PlaybackBar() {}

    static void show(View view) {
        animate(view, true, 0);
    }

    static void hide(View view) {
        animate(view, false, 0);
    }

    static void animate(View view, boolean opening, float offset) {
        if (view.getVisibility() == (opening ? View.VISIBLE : View.GONE)) return;
        AnimationSet motion = new AnimationSet(true);
        motion.addAnimation(new AlphaAnimation(opening ? 0f : 1f, opening ? 1f : 0f));
        if (offset != 0) {
            motion.addAnimation(new TranslateAnimation(Animation.RELATIVE_TO_SELF, opening ? offset : 0f,
                    Animation.RELATIVE_TO_SELF, opening ? 0f : offset, Animation.ABSOLUTE, 0, Animation.ABSOLUTE, 0));
        }
        motion.setDuration(opening ? 170 : 140);
        // A drawing animation lets input and focus follow the new visibility immediately.
        view.startAnimation(motion);
        view.setVisibility(opening ? View.VISIBLE : View.GONE);
    }
}
