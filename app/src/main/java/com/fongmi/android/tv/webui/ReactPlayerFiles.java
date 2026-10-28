package com.fongmi.android.tv.webui;

import android.content.Intent;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.FragmentActivity;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Danmaku;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.FileUtil;
import java.util.function.Supplier;

/** Reuses the native chooser, including the TV fallback and content URI materialization. */
public final class ReactPlayerFiles {
    private final ActivityResultLauncher<Intent> subtitle;
    private final ActivityResultLauncher<Intent> danmaku;
    public ReactPlayerFiles(FragmentActivity activity, Supplier<PlayerManager> player) {
        subtitle = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result ->
                FileChooser.getUri(result, uri -> {
                    if (!activity.isFinishing() && !activity.isDestroyed() && player.get() != null)
                        player.get().setSub(Sub.from(FileUtil.getDisplayName(uri), uri.toString()));
                }));
        danmaku = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result ->
                FileChooser.getUri(result, uri -> {
                    if (!activity.isFinishing() && !activity.isDestroyed() && player.get() != null)
                        player.get().setDanmaku(Danmaku.from(FileUtil.getDisplayName(uri), uri.toString()));
                }));
    }
    public void chooseSubtitle() { FileChooser.from(subtitle).show(new String[]{"text/*", "application/octet-stream", "application/x-subrip", "application/ttml+xml"}); }
    public void chooseDanmaku() { FileChooser.from(danmaku).show(new String[]{"text/*", "application/xml"}); }
}
