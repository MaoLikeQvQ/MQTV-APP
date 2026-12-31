package com.fongmi.android.tv.update;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;

public final class ApkDelta {
    private ApkDelta() {}

    private static byte[] digest(File file) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        try (var stream = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int count;
            while ((count = stream.read(buffer)) != -1) hash.update(buffer, 0, count);
        }
        return hash.digest();
    }

    // MQD1: base SHA-256 followed by signed lengths. Negative lengths copy from the base.
    public static void apply(File base, File patch, String hash, long size, File output, long targetSize) throws Exception {
        if (patch.length() != size) throw new IOException("增量包大小不符");
        StringBuilder hex = new StringBuilder();
        for (byte value : digest(patch)) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
        if (!hex.toString().equalsIgnoreCase(hash)) throw new IOException("增量包校验失败");
        try (var input = new DataInputStream(new BufferedInputStream(new FileInputStream(patch)));
             var source = new RandomAccessFile(base, "r")) {
            if (input.readInt() != 0x4d514431) throw new IOException("增量包格式错误");
            byte[] expected = new byte[32];
            input.readFully(expected);
            if (!Arrays.equals(expected, digest(base))) throw new IOException("当前安装包不匹配");
            try (var out = new BufferedOutputStream(new FileOutputStream(output))) {
                byte[] buffer = new byte[65536];
                long remaining = targetSize;
                while (remaining > 0) {
                    int length = input.readInt();
                    long left = Math.abs((long) length);
                    if (left == 0 || left > remaining) throw new IOException("增量数据越界");
                    if (length < 0) source.seek(input.readInt());
                    remaining -= left;
                    while (left > 0) {
                        int count = (int) Math.min(left, buffer.length);
                        if (length < 0) source.readFully(buffer, 0, count);
                        else input.readFully(buffer, 0, count);
                        out.write(buffer, 0, count);
                        left -= count;
                    }
                }
                if (input.read() != -1) throw new IOException("增量包尾部异常");
            }
        }
    }
}
