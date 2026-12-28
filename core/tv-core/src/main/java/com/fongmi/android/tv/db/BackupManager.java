package com.fongmi.android.tv.db;

import com.fongmi.tv.core.TvCore;

import android.util.Log;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Backup;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Formatters;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.utils.Path;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class BackupManager {

    private static final String TAG = BackupManager.class.getSimpleName();
    private static final int MAX_BACKUPS = 7;
    private static final String BACKUP_EXTENSION = ".tv";
    private static final String LEGACY_BACKUP_PREFIX = "tv-";
    private static final String LEGACY_BACKUP_SUFFIX = ".bk.gz";

    /** Called on a bridge worker only after an explicit backup or restore action. */
    public static void requireStorage() throws IOException, InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean allowed = new AtomicBoolean();
        App.post(() -> {
            if (App.activity() instanceof FragmentActivity activity && !activity.isFinishing() && !activity.isDestroyed()) {
                TvCore.host().requestFile(activity, granted -> {
                    allowed.set(granted);
                    done.countDown();
                });
            } else done.countDown();
        });
        if (!done.await(30, TimeUnit.SECONDS) || !allowed.get()) throw new IOException("未获得备份文件访问权限");
    }

    public static void backup(Callback callback) {
        Task.executeSerial(() -> {
            boolean success;
            try { success = save(); }
            catch (RuntimeException error) {
                Log.w(TAG, "Unable to create backup");
                success = false;
            }
            post(callback, success);
            if (success) trim();
        });
    }

    public static void restore(File file, Callback callback) {
        Task.executeSerial(() -> {
            boolean restored;
            try { restored = restore(file); }
            catch (RuntimeException error) {
                Log.w(TAG, "Unable to restore backup");
                restored = false;
            }
            post(callback, restored);
        });
    }

    public static List<File> getFiles() {
        migrate();
        List<File> backups = new ArrayList<>(Path.list(Path.backup()));
        backups.removeIf(file -> !file.isFile() || !file.getName().endsWith(BACKUP_EXTENSION));
        for (File file : Path.list(Path.tv())) if (isUnmigratedLegacy(file)) backups.add(file);
        backups.sort(Comparator.comparingLong(File::lastModified).reversed());
        return backups;
    }

    private static boolean save() {
        Backup backup = Backup.create();
        File file = new File(Path.backup(), LocalDate.now().format(Formatters.DATE) + BACKUP_EXTENSION);
        return !backup.getConfig().isEmpty() && FileUtil.gzipCompress(backup.toString().getBytes(StandardCharsets.UTF_8), file);
    }

    private static boolean restore(File file) {
        Backup backup = Backup.objectFrom(FileUtil.readGzip(file));
        boolean valid = !backup.getConfig().isEmpty();
        if (valid) backup.restore();
        return valid;
    }

    private static void post(Callback callback, boolean success) {
        App.post(success ? callback::success : callback::error);
    }

    private static void trim() {
        getFiles().stream().skip(MAX_BACKUPS).forEach(Path::clear);
    }

    private static void migrate() {
        for (File file : Path.list(Path.tv())) if (isLegacy(file)) migrate(file);
    }

    private static boolean isLegacy(File file) {
        String name = file.getName();
        return file.isFile() && name.startsWith(LEGACY_BACKUP_PREFIX) && name.endsWith(LEGACY_BACKUP_SUFFIX);
    }

    private static void migrate(File file) {
        File target = getMigrationTarget(file);
        if (target.exists()) return;
        try {
            Path.move(file, target);
        } catch (IOException e) {
            Log.w(TAG, "Unable to migrate backup file=" + file, e);
        }
    }

    private static boolean isUnmigratedLegacy(File file) {
        return isLegacy(file) && !getMigrationTarget(file).exists();
    }

    private static File getMigrationTarget(File file) {
        String name = file.getName();
        String date = name.substring(LEGACY_BACKUP_PREFIX.length(), name.length() - LEGACY_BACKUP_SUFFIX.length());
        return new File(Path.backup(), date + BACKUP_EXTENSION);
    }
}
