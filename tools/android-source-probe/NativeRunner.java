package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;

/** Runs only native probes, independently of the evolving playback UI fixture. */
public class NativeRunner extends Instrumentation {
    private Bundle args;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        this.args = args;
        start();
    }

    @Override
    public void onStart() {
        NativeCompatProbe.run(this, args);
    }
}
