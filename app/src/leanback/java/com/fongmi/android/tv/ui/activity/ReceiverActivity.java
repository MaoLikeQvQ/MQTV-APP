package com.fongmi.android.tv.ui.activity;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;

import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivityReceiverBinding;
import com.fongmi.android.tv.service.DLNARendererService;
import com.fongmi.android.tv.utils.Util;

/** Show receiver availability without acquiring the current playback session. */
public final class ReceiverActivity extends AppCompatActivity implements ServiceConnection {
    private ActivityReceiverBinding binding;
    private boolean bound;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        binding = ActivityReceiverBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        Util.hideSystemUI(this);
        binding.device.setText(Util.getDeviceName());
        binding.back.setOnClickListener(v -> finish());
        binding.back.requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        binding.status.setText(R.string.receiver_starting);
        bound = bindService(new Intent(this, DLNARendererService.class), this, BIND_AUTO_CREATE);
        if (!bound) showStatus(false);
    }

    @Override
    protected void onStop() {
        if (bound) unbindService(this);
        bound = false;
        super.onStop();
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        showStatus(((DLNARendererService.LocalBinder) service).getService().isRegistered());
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        showStatus(false);
    }

    private void showStatus(boolean ready) {
        binding.status.setText(ready ? R.string.receiver_ready : R.string.receiver_error);
        binding.status.setTextColor(getColor(ready ? R.color.mq_playback_accent : R.color.white));
    }
}
