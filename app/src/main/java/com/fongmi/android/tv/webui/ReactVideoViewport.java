package com.fongmi.android.tv.webui;

/** Converts the local React slot from CSS pixels into its actual native host coordinates. */
public record ReactVideoViewport(int x, int y, int width, int height, int clipLeft, int clipTop, int clipRight, int clipBottom) {
    public boolean visible() { return clipRight > clipLeft && clipBottom > clipTop; }
    public static ReactVideoViewport resolve(double x, double y, double width, double height,
                                            double viewportWidth, double viewportHeight, int hostWidth, int hostHeight) {
        for (double value : new double[]{x, y, width, height, viewportWidth, viewportHeight})
            if (!Double.isFinite(value) || Math.abs(value) > 32768) throw new IllegalArgumentException("无效的播放区域");
        if (width <= 0 || height <= 0 || viewportWidth <= 0 || viewportHeight <= 0 || hostWidth <= 0 || hostHeight <= 0
                || width > viewportWidth * 4 || height > viewportHeight * 4) throw new IllegalArgumentException("无效的播放区域尺寸");
        double scaleX = hostWidth / viewportWidth, scaleY = hostHeight / viewportHeight;
        int left = (int)Math.round(x * scaleX), top = (int)Math.round(y * scaleY);
        int w = Math.max(1, (int)Math.round(width * scaleX)), h = Math.max(1, (int)Math.round(height * scaleY));
        return new ReactVideoViewport(left, top, w, h, Math.max(0, -left), Math.max(0, -top), Math.min(w, hostWidth - left), Math.min(h, hostHeight - top));
    }
}
