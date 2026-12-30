package com.maxjubayeryt.modbundle.utils;

import android.content.Context;
import android.graphics.Color;
import android.view.View;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.google.android.material.color.MaterialColors;

/**
 * Resolves Material 3 color roles from the current theme, so views colored
 * from Java (tabs, badges, chips, switches) follow the selected color source
 * — dynamic, default, preset or custom — instead of a hardcoded hex.
 */
public final class ThemeColors {
    private ThemeColors() {}

    @ColorInt
    public static int get(@NonNull Context context, @AttrRes int attr) {
        return MaterialColors.getColor(context, attr, Color.MAGENTA);
    }

    @ColorInt
    public static int get(@NonNull View view, @AttrRes int attr) {
        return MaterialColors.getColor(view, attr, Color.MAGENTA);
    }

    public static int primary(View v) { return get(v, com.google.android.material.R.attr.colorPrimary); }
    public static int onPrimary(View v) { return get(v, com.google.android.material.R.attr.colorOnPrimary); }
    public static int primaryContainer(View v) { return get(v, com.google.android.material.R.attr.colorPrimaryContainer); }
    public static int onPrimaryContainer(View v) { return get(v, com.google.android.material.R.attr.colorOnPrimaryContainer); }
    public static int secondary(View v) { return get(v, com.google.android.material.R.attr.colorSecondary); }
    public static int tertiary(View v) { return get(v, com.google.android.material.R.attr.colorTertiary); }
    public static int onSurface(View v) { return get(v, com.google.android.material.R.attr.colorOnSurface); }
    public static int onSurfaceVariant(View v) { return get(v, com.google.android.material.R.attr.colorOnSurfaceVariant); }
    public static int surface(View v) { return get(v, com.google.android.material.R.attr.colorSurface); }
    public static int surfaceContainer(View v) { return get(v, com.google.android.material.R.attr.colorSurfaceContainer); }
    public static int surfaceContainerHigh(View v) { return get(v, com.google.android.material.R.attr.colorSurfaceContainerHigh); }
    public static int surfaceContainerHighest(View v) { return get(v, com.google.android.material.R.attr.colorSurfaceContainerHighest); }
    public static int outline(View v) { return get(v, com.google.android.material.R.attr.colorOutline); }
    public static int outlineVariant(View v) { return get(v, com.google.android.material.R.attr.colorOutlineVariant); }
    public static int error(View v) { return get(v, com.google.android.material.R.attr.colorError); }

    public static int surface(@NonNull Context context) { return get(context, com.google.android.material.R.attr.colorSurface); }
    public static int primary(@NonNull Context context) { return get(context, com.google.android.material.R.attr.colorPrimary); }
    public static int onSurface(@NonNull Context context) { return get(context, com.google.android.material.R.attr.colorOnSurface); }
    public static int error(@NonNull Context context) { return get(context, com.google.android.material.R.attr.colorError); }

    public static int success(View v) {
        return v.getContext().getResources().getColor(com.maxjubayeryt.modbundle.R.color.md_success, v.getContext().getTheme());
    }
}
