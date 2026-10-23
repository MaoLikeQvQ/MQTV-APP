package com.fongmi.android.tv.update;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

/** Checks downloaded APKs before handing them to the system installer. */
public final class UpdatePackageVerifier {
    private UpdatePackageVerifier() {}

    @SuppressWarnings("deprecation")
    public static void verify(File file, String expectedHash, long expectedSize, long expectedCode) throws Exception {
        if (file == null || !file.isFile() || file.length() == 0) throw new Exception("安装包不存在或下载未完成");
        if (expectedSize > 0 && file.length() != expectedSize) throw new Exception("安装包大小不符，请重新下载");
        if (expectedHash != null && !expectedHash.isEmpty()) {
            if (!expectedHash.matches("[0-9a-fA-F]{64}")) throw new Exception("更新信息中的校验值无效");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream input = new FileInputStream(file)) {
                byte[] buffer = new byte[16384];
                int count;
                while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte value : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            if (!hex.toString().equalsIgnoreCase(expectedHash)) throw new Exception("安装包校验失败，请重新下载");
        }
        PackageManager manager = App.get().getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo archive = manager.getPackageArchiveInfo(file.getAbsolutePath(), flags);
        if (archive == null || archive.applicationInfo == null) throw new Exception("无法解析安装包，请重新下载");
        if (!BuildConfig.APPLICATION_ID.equals(archive.packageName)) throw new Exception("安装包不属于当前应用");
        long code = Build.VERSION.SDK_INT >= 28 ? archive.getLongVersionCode() : archive.versionCode;
        if (code <= BuildConfig.VERSION_CODE) throw new Exception("安装包版本未高于当前版本");
        if (expectedCode > 0 && code != expectedCode) throw new Exception("安装包版本与更新信息不符");
        if (archive.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) throw new Exception("安装包不支持当前安卓版本");
        PackageInfo installed = manager.getPackageInfo(BuildConfig.APPLICATION_ID, flags);
        if (!sameSigner(manager, installed, archive)) throw new Exception("安装包签名与当前应用不一致");
    }

    @SuppressWarnings("deprecation")
    private static boolean sameSigner(PackageManager manager, PackageInfo installed, PackageInfo archive) {
        if (Build.VERSION.SDK_INT < 28) return sameSignatures(installed.signatures, archive.signatures);
        if (installed.signingInfo == null || archive.signingInfo == null) return false;
        Signature[] current = installed.signingInfo.getApkContentsSigners();
        Signature[] incoming = archive.signingInfo.getApkContentsSigners();
        if (current == null || incoming == null || current.length == 0 || incoming.length == 0) return false;
        if (installed.signingInfo.hasMultipleSigners() || archive.signingInfo.hasMultipleSigners()) {
            return sameSignatures(current, incoming);
        }
        if (manager.hasSigningCertificate(BuildConfig.APPLICATION_ID, incoming[0].toByteArray(), PackageManager.CERT_INPUT_RAW_X509)) return true;
        // A rotated update may include the installed signer in its verified signing lineage.
        Signature[] history = archive.signingInfo.getSigningCertificateHistory();
        return history != null && Arrays.asList(history).contains(current[0]);
    }

    private static boolean sameSignatures(Signature[] first, Signature[] second) {
        return first != null && second != null && first.length > 0 && first.length == second.length
                && new HashSet<>(Arrays.asList(first)).equals(new HashSet<>(Arrays.asList(second)));
    }
}
