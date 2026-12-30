package com.maxjubayeryt.modbundle.utils;

import android.animation.Animator;
import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;

import com.maxjubayeryt.modbundle.R;

/**
 * Material 3 Expressive motion for ModBundle, implemented from the published
 * M3 motion tokens (emphasized / emphasized-decelerate / emphasized-accelerate
 * easing and spring-like overshoot keyframes) rather than copied from any
 * other app's animation code. Respects the system "remove animations"
 * setting, like the platform transitions do.
 */
public final class AnimationManager {
    private AnimationManager() {}

    public static final PathInterpolator EMPHASIZED = new PathInterpolator(0.2f, 0f, 0f, 1f);
    public static final PathInterpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    public static final PathInterpolator EMPHASIZED_ACCELERATE = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);
    public static final PathInterpolator STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);

    public static boolean isEnabled(@NonNull Context context) {
        try {
            return Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (Exception e) {
            return true;
        }
    }

    /** Window enter/exit animation for an activity (also declared in AppTheme). */
    public static void applyToActivity(@NonNull Activity activity) {
        try {
            activity.getWindow().setWindowAnimations(R.style.Animation_App_Expressive);
        } catch (Exception ignored) {}
    }

    /** Fade + small rise used when a tab/pane becomes visible. */
    public static void enter(@Nullable View view) {
        if (view == null || !isEnabled(view.getContext())) return;
        float dy = 12f * view.getResources().getDisplayMetrics().density;
        view.setAlpha(0f);
        view.setTranslationY(dy);
        Animator a = ObjectAnimator.ofPropertyValuesHolder(view,
                PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, dy, 0f));
        a.setDuration(280);
        a.setInterpolator(EMPHASIZED_DECELERATE);
        a.start();
    }

    /** Crossfade a view in after a visibility flip, without moving it. */
    public static void fadeIn(@Nullable View view) {
        if (view == null || !isEnabled(view.getContext())) return;
        view.setAlpha(0f);
        Animator a = ObjectAnimator.ofFloat(view, View.ALPHA, 0f, 1f);
        a.setDuration(220);
        a.setInterpolator(STANDARD);
        a.start();
    }

    /** Spring-like press feedback: scale dips past target slightly, then settles. */
    public static void springPress(@NonNull View view) {
        if (!isEnabled(view.getContext())) return;
        view.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                PropertyValuesHolder sx = PropertyValuesHolder.ofKeyframe(View.SCALE_X,
                        Keyframe.ofFloat(0f, 1f), Keyframe.ofFloat(0.55f, 0.94f), Keyframe.ofFloat(1f, 1f));
                PropertyValuesHolder sy = PropertyValuesHolder.ofKeyframe(View.SCALE_Y,
                        Keyframe.ofFloat(0f, 1f), Keyframe.ofFloat(0.55f, 0.94f), Keyframe.ofFloat(1f, 1f));
                ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v, sx, sy);
                a.setDuration(220);
                a.setInterpolator(EMPHASIZED_DECELERATE);
                a.start();
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                ObjectAnimator.ofFloat(v, View.SCALE_X, 1f).setDuration(160).start();
                ObjectAnimator.ofFloat(v, View.SCALE_Y, 1f).setDuration(160).start();
            }
            return false;
        });
    }

    /** Staggered fade/rise for a container's rows, capped so long lists stay snappy. */
    public static void stagger(@Nullable ViewGroup parent, int maxItems) {
        if (parent == null || !isEnabled(parent.getContext())) return;
        int n = Math.min(parent.getChildCount(), Math.max(1, maxItems));
        for (int i = 0; i < n; i++) {
            View child = parent.getChildAt(i);
            float dy = 10f * child.getResources().getDisplayMetrics().density;
            child.setAlpha(0f);
            child.setTranslationY(dy);
            final int delay = i * 28;
            Animator a = ObjectAnimator.ofPropertyValuesHolder(child,
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, dy, 0f));
            a.setStartDelay(delay);
            a.setDuration(300);
            a.setInterpolator(EMPHASIZED_DECELERATE);
            a.start();
        }
    }

    @NonNull
    public static RecyclerView.ItemAnimator expressiveItemAnimator() {
        DefaultItemAnimator animator = new DefaultItemAnimator();
        animator.setAddDuration(280);
        animator.setRemoveDuration(180);
        animator.setMoveDuration(280);
        animator.setChangeDuration(220);
        return animator;
    }

    /** Active-transition helpers for startActivity calls (API 26+ safe). */
    public static void overridePending( Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < 26) return;
        activity.overridePendingTransition(R.anim.expressive_enter, R.anim.expressive_exit);
    }
}
