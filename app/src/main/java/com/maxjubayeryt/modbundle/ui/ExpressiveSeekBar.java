package com.maxjubayeryt.modbundle.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * SeekBar with the Material 3 Expressive slider look: split track with a gap
 * around a thin vertical-bar handle, and a small end dot. A layout that sets
 * its own progressDrawable/thumb keeps those and only gains the parts it did
 * not specify. Own implementation of the expressive slider style.
 */
public class ExpressiveSeekBar extends SeekBar {

    public ExpressiveSeekBar(Context context) {
        super(context);
        applyLook(null);
    }

    public ExpressiveSeekBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        applyLook(attrs);
    }

    public ExpressiveSeekBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        applyLook(attrs);
    }

    private void applyLook(@Nullable AttributeSet attrs) {
        float density = getResources().getDisplayMetrics().density;
        int primary = com.google.android.material.color.MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorPrimary, 0xFF6750A4);

        boolean ownThumb = attrs != null && attrs.getAttributeValue(
                "http://schemas.android.com/apk/res/android", "thumb") != null;
        if (!ownThumb) {
            GradientDrawable handle = new GradientDrawable();
            handle.setColor(primary);
            handle.setCornerRadius(2 * density);
            handle.setSize(Math.round(4 * density), Math.round(28 * density));
            setThumb(handle);
        }
        setSplitTrack(false);

        boolean ownTrack = attrs != null && attrs.getAttributeValue(
                "http://schemas.android.com/apk/res/android", "progressDrawable") != null;
        if (ownTrack) return;

        int inactive = com.google.android.material.color.MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFF464646);
        setProgressDrawable(new TrackDrawable(density, primary, inactive));
        int side = Math.round(8 * density);
        int vertical = Math.round(4 * density);
        setPadding(side, vertical, side, vertical);
    }

    private static class TrackDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final float density;
        private final int active;
        private final int inactive;

        TrackDrawable(float density, int active, int inactive) {
            this.density = density;
            this.active = active;
            this.inactive = inactive;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float half = 5 * density;
            float inner = 2 * density;
            float gap = 7 * density;
            float top = bounds.exactCenterY() - half;
            float bottom = bounds.exactCenterY() + half;
            float start = bounds.left - 4 * density;
            float end = bounds.right + 4 * density;
            float fraction = getLevel() / 10000f;
            boolean rtl = false;
            try { rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL; } catch (Throwable ignored) {}
            float handle = bounds.left + (rtl ? 1 - fraction : fraction) * bounds.width();

            drawPart(canvas, start, top, handle - gap, bottom, half, inner, rtl ? inactive : active);
            drawPart(canvas, handle + gap, top, end, bottom, inner, half, rtl ? active : inactive);

            float dot = rtl ? start + half : end - half;
            if (Math.abs(dot - handle) > gap) {
                paint.setColor(active);
                canvas.drawCircle(dot, bounds.exactCenterY(), 2 * density, paint);
            }
        }

        private void drawPart(Canvas canvas, float left, float top, float right, float bottom,
                              float leftRadius, float rightRadius, int color) {
            if (right - left <= 0) return;
            rect.set(left, top, right, bottom);
            path.reset();
            path.addRoundRect(rect, new float[]{leftRadius, leftRadius, rightRadius, rightRadius,
                    rightRadius, rightRadius, leftRadius, leftRadius}, Path.Direction.CW);
            paint.setColor(color);
            canvas.drawPath(path, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
