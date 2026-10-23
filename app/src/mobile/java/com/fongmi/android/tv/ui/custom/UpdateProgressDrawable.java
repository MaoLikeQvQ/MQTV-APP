package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class UpdateProgressDrawable extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring = new RectF();
    private final int size;
    private ColorStateList tint;
    private int alpha = 255;
    private int progress;

    public UpdateProgressDrawable(Context context) {
        size = Math.round(24 * context.getResources().getDisplayMetrics().density);
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, value, true);
        tint = ColorStateList.valueOf(value.data);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setProgress(int progress) {
        this.progress = Math.max(0, Math.min(100, progress));
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        float stroke = Math.min(getBounds().width(), getBounds().height()) / 10f;
        paint.setStrokeWidth(stroke);
        ring.set(getBounds());
        ring.inset(stroke, stroke);
        int color = tint.getColorForState(getState(), tint.getDefaultColor());
        paint.setColor(color);
        int opacity = Color.alpha(color) * alpha / 255;
        paint.setAlpha(opacity / 5);
        canvas.drawOval(ring, paint);
        paint.setAlpha(opacity);
        canvas.drawArc(ring, -90, progress * 3.6f, false, paint);
    }

    @Override
    public void setTint(int color) {
        setTintList(ColorStateList.valueOf(color));
    }

    @Override
    public void setTintList(@Nullable ColorStateList tint) {
        this.tint = tint == null ? ColorStateList.valueOf(Color.GRAY) : tint;
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return tint.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        invalidateSelf();
        return isStateful();
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }
}
