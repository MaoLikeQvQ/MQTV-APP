package com.fongmi.android.tv.probe;

import android.os.Bundle;
import android.widget.FrameLayout;

import androidx.fragment.app.FragmentActivity;

/** Empty isolated FragmentActivity used to host the production update dialog. */
public final class UpdatePromptProbeActivity extends FragmentActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(new FrameLayout(this));
    }
}
