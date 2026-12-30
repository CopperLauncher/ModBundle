package com.maxjubayeryt.modbundle.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ProgressBar;

import com.maxjubayeryt.modbundle.R;

/**
 * Material 3 Expressive loading indicator: a filled shape that morphs between
 * rounded forms while it slowly turns (the expressive counterpart of the
 * classic circular spinner). Implemented from the published expressive
 * loading-indicator behavior with ModBundle's own code; extends ProgressBar
 * so it can replace any spinner. Optionally "contained" — drawn on a
 * primary-container circle like the M3 contained variant.
 */
public class ExpressiveLoadingView extends ProgressBar {
    private static final int POINTS = 96;
    private static final float[][] SHAPES = buildShapes();
    private static final long STEP_MS = 900;
    private static final float MORPH_PART = 0.55f;
    private static final float DEFAULT_SIZE_DP = 48f;

    private final Paint containerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final OvershootInterpolator spring = new OvershootInterpolator(1.6f);
    private final float[] radiiX = new float[POINTS];
    private final float[] radiiY = new float[POINTS];
    private boolean contained;
    private float time;
    private ValueAnimator animator;

    public ExpressiveLoadingView(Context context) { this(context, null); }

    public ExpressiveLoadingView(Context context, AttributeSet attrs) {
        super(context, attrs, 0);
        int primary = com.google.android.material.color.MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4);
        int shapeColor = primary;
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.ModBundleLoadingView);
        if (a != null) {
            shapeColor = a.getColor(R.styleable.ModBundleLoadingView_loaderColor, primary);
            contained = a.getBoolean(R.styleable.ModBundleLoadingView_loaderContained, false);
            a.recycle();
        }
        if (contained) {
            containerPaint.setColor(com.google.android.material.color.MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF));
            shapePaint.setColor(com.google.android.material.color.MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorOnPrimaryContainer, 0xFF21005D));
        } else {
            shapePaint.setColor(shapeColor);
        }
        shapePaint.setStyle(Paint.Style.FILL);
        containerPaint.setStyle(Paint.Style.FILL);
        setIndeterminateDrawable(null);
    }

    @Override
    protected synchronized void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int def = Math.round(DEFAULT_SIZE_DP * getResources().getDisplayMetrics().density);
        int w = resolveSize(def + getPaddingLeft() + getPaddingRight(), widthMeasureSpec);
        int h = resolveSize(def + getPaddingTop() + getPaddingBottom(), heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        float availW = getWidth() - getPaddingLeft() - getPaddingRight();
        float availH = getHeight() - getPaddingTop() - getPaddingBottom();
        float size = Math.min(availW, availH);
        if (size <= 0) return;
        float cx = getPaddingLeft() + availW / 2f;
        float cy = getPaddingTop() + availH / 2f;

        if (contained) canvas.drawCircle(cx, cy, size / 2f, containerPaint);
        float radius = size / 2f * (contained ? 0.58f : 0.95f);

        int step = (int) time;
        float local = time - step;
        float[] from = SHAPES[Math.floorMod(step, SHAPES.length)];
        float[] to = SHAPES[Math.floorMod(step + 1, SHAPES.length)];
        float morph = local >= MORPH_PART ? 1f : spring.getInterpolation(local / MORPH_PART);
        double turn = Math.toRadians(time * 140.0);

        for (int i = 0; i < POINTS; i++) {
            float r = (from[i] + (to[i] - from[i]) * morph) * radius;
            double angle = Math.PI * 2.0 * i / POINTS + turn;
            radiiX[i] = cx + (float) (Math.cos(angle) * r);
            radiiY[i] = cy + (float) (Math.sin(angle) * r);
        }
        path.rewind();
        path.moveTo((radiiX[POINTS - 1] + radiiX[0]) / 2f, (radiiY[POINTS - 1] + radiiY[0]) / 2f);
        for (int i = 0; i < POINTS; i++) {
            int next = (i + 1) % POINTS;
            path.quadTo(radiiX[i], radiiY[i], (radiiX[i] + radiiX[next]) / 2f, (radiiY[i] + radiiY[next]) / 2f);
        }
        path.close();
        canvas.drawPath(path, shapePaint);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(android.view.View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateAnimator();
    }

    private void updateAnimator() {
        boolean systemOff = false;
        try {
            systemOff = Settings.Global.getFloat(getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception ignored) {}
        if (!systemOff && isAttachedToWindow() && getVisibility() == VISIBLE) startAnimator();
        else stopAnimator();
    }

    private void startAnimator() {
        if (animator != null) return;
        animator = ValueAnimator.ofFloat(0f, SHAPES.length);
        animator.setDuration(STEP_MS * SHAPES.length);
        animator.setInterpolator(new LinearInterpolator());
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(animation -> {
            time = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stopAnimator() {
        if (animator == null) return;
        animator.cancel();
        animator = null;
    }

    /** Radius of each shape in POINTS directions, largest value normalized to 1. */
    private static float[][] buildShapes() {
        float[][] shapes = new float[6][POINTS];
        for (int i = 0; i < POINTS; i++) {
            double t = Math.PI * 2.0 * i / POINTS;
            shapes[0][i] = (float) (1.0 + 0.10 * Math.cos(8 * t));
            shapes[1][i] = (float) polygon(t, 5, 0.72);
            shapes[2][i] = (float) (1.0 + 0.17 * Math.cos(4 * t));
            shapes[3][i] = (float) (0.62 / Math.sqrt(Math.pow(0.62 * Math.cos(t), 2) + Math.pow(Math.sin(t), 2)));
            shapes[4][i] = (float) (1.0 + 0.13 * Math.cos(12 * t));
            shapes[5][i] = (float) polygon(t, 4, 0.8);
        }
        for (float[] shape : shapes) {
            float max = 0f;
            for (float v : shape) max = Math.max(max, v);
            for (int i = 0; i < POINTS; i++) shape[i] /= max;
        }
        return shapes;
    }

    private static double polygon(double t, int sides, double sharpness) {
        double sector = Math.PI * 2.0 / sides;
        double local = ((t % sector) + sector) % sector - sector / 2.0;
        double poly = Math.cos(sector / 2.0) / Math.cos(local);
        return 1.0 + (poly - 1.0) * sharpness;
    }
}
