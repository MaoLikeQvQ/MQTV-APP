package com.fongmi.android.tv.webui.service;

/** Renders QR codes locally without disclosing their contents to an image service. */
public final class QrImage {
    private QrImage() {}

    public static String png(String url) throws Exception {
        var matrix = new com.google.zxing.MultiFormatWriter().encode(url, com.google.zxing.BarcodeFormat.QR_CODE, 660, 660);
        var bitmap = android.graphics.Bitmap.createBitmap(660, 660, android.graphics.Bitmap.Config.RGB_565);
        try (var bytes = new java.io.ByteArrayOutputStream()) {
            for (int y = 0; y < 660; y++) for (int x = 0; x < 660; x++) bitmap.setPixel(x, y, matrix.get(x, y) ? android.graphics.Color.BLACK : android.graphics.Color.WHITE);
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes);
            return "data:image/png;base64," + android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP);
        } finally { bitmap.recycle(); }
    }
}
