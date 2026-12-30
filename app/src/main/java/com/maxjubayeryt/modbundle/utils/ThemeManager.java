package com.maxjubayeryt.modbundle.utils;

import android.app.Activity;
import android.graphics.Color;

import com.google.android.material.color.DynamicColors;

/**
 * ModBundle's theme manager. Mode (system/light/dark) is applied by
 * ModBundleApp; color source is applied here per activity, before
 * setContentView:
 * <ul>
 *   <li>{@code dynamic} — Material You wallpaper colors, Android 12+ only</li>
 *   <li>{@code default} — ModBundle's built-in scheme (values/colors.xml)</li>
 *   <li>{@code preset_&lt;id&gt;} — one of {@link #PRESETS}, a full M3 scheme
 *       generated for that seed, works on every Android version</li>
 *   <li>{@code custom} — a scheme generated from the user's own color. The
 *       generated overlays exist in 10-degree hue steps (36 schemes), so the
 *       closest step is applied, then the accent-lightness and
 *       background-darkness variant overlays on top.</li>
 * </ul>
 * This replaces ModBundle's old 5-preset accent-only overlays with full
 * schemes, adapted to ModBundle's own PrefManager storage.
 */
public final class ThemeManager {

    public static final String SOURCE_DYNAMIC = "dynamic";
    public static final String SOURCE_DEFAULT = "default";
    public static final String SOURCE_CUSTOM = "custom";
    public static final String SOURCE_PRESET_PREFIX = "preset_";

    public static final int MAX_LIGHTNESS = 2;
    public static final int MAX_DARKNESS = 4;
    public static final int DEFAULT_CUSTOM_COLOR = 0xFF1976D2;

    /** Ready-made looks: id, label, seed color. */
    public static final class Preset {
        public final String id;
        public final String label;
        public final int seed;
        Preset(String id, String label, int seed) { this.id = id; this.label = label; this.seed = seed; }
        public String sourceKey() { return SOURCE_PRESET_PREFIX + id; }
    }

    public static final Preset[] PRESETS = {
            new Preset("crimson", "Crimson", 0xFFC62828),
            new Preset("sunset", "Sunset", 0xFFEF6C00),
            new Preset("gold", "Gold", 0xFFC9A227),
            new Preset("forest", "Forest", 0xFF2E7D32),
            new Preset("mint", "Mint", 0xFF26A69A),
            new Preset("ocean", "Ocean", 0xFF1976D2),
            new Preset("midnight", "Midnight", 0xFF3949AB),
            new Preset("lavender", "Lavender", 0xFF7E57C2),
            new Preset("rose", "Rose", 0xFFD81B60),
            new Preset("copper", "Copper", 0xFFB87333),
            new Preset("amoled", "AMOLED", 0xFF8D6E63),
    };

    private ThemeManager() {}

    /** Call at the very top of onCreate(), before setContentView(). */
    public static void apply(Activity activity) {
        try {
            AnimationManager.applyToActivity(activity);
            PrefManager prefs = new PrefManager(activity);
            String source = prefs.getColorSource();

            if (SOURCE_DYNAMIC.equals(source)) {
                if (DynamicColors.isDynamicColorAvailable()) {
                    DynamicColors.applyToActivityIfAvailable(activity);
                }
                return;
            }
            if (SOURCE_CUSTOM.equals(source)) {
                int color = prefs.getCustomColor();
                int hue = nearestHueStep(color);
                applyStyleByName(activity, "ThemeOverlay.App.Hue" + hue);
                int lightness = prefs.getCustomLightness();
                if (lightness != 0) {
                    String tag = lightness < 0 ? "m" + (-lightness) : "p" + lightness;
                    applyStyleByName(activity, "ThemeOverlay.App.Hue" + hue + "L" + tag);
                }
                int darkness = prefs.getCustomDarkness();
                if (darkness > 0) {
                    applyStyleByName(activity, "ThemeOverlay.App.Darkness" + Math.min(darkness, MAX_DARKNESS));
                }
                return;
            }
            if (source != null && source.startsWith(SOURCE_PRESET_PREFIX)) {
                applyStyleByName(activity, "ThemeOverlay.App.Preset_" + source.substring(SOURCE_PRESET_PREFIX.length()));
            }
            // SOURCE_DEFAULT: base AppTheme scheme, nothing to apply.
        } catch (Exception e) {
            android.util.Log.e("ThemeManager", "Failed to apply color theme, falling back to default", e);
        }
    }

    private static void applyStyleByName(Activity activity, String styleName) {
        try {
            int id = activity.getResources().getIdentifier(styleName, "style", activity.getPackageName());
            if (id != 0) activity.getTheme().applyStyle(id, true);
        } catch (Exception ignored) {}
    }

    /** Hue (0-359) of a color, matching the generated overlay steps. */
    public static int hueOf(int color) {
        float[] hsv = new float[3];
        Color.RGBToHSV(Color.red(color), Color.green(color), Color.blue(color), hsv);
        return Math.round(hsv[0]) % 360;
    }

    public static int nearestHueStep(int color) {
        return (Math.round(hueOf(color) / 10f) * 10) % 360;
    }

    /** Tone an accent shifts to at a lightness level; used for swatch previews. */
    public static int accentTone(int tone, int lightness, boolean night) {
        if (lightness <= -2) return tone - (night ? 20 : 8);
        if (lightness == -1) return tone - (night ? 10 : 4);
        if (lightness == 1) return tone + (night ? 4 : 4);
        if (lightness >= 2) return tone + (night ? 8 : 8);
        return tone;
    }

    /** Background tone at a darkness level; used for swatch previews. */
    public static double backgroundTone(int darkness, boolean night) {
        if (night) return darkness >= MAX_DARKNESS ? 0 : 6 * (1 - 0.2 * darkness);
        return 98 - 4.5 * darkness;
    }

    /** Source labels shown in Settings, in spinner order. */
    public static String[] sourceLabels() {
        String[] labels = new String[PRESETS.length + 3];
        labels[0] = "Material You (wallpaper)";
        labels[1] = "ModBundle default";
        int i = 2;
        for (Preset p : PRESETS) labels[i++] = p.label;
        labels[i] = "Custom color";
        return labels;
    }

    public static String sourceForIndex(int index) {
        if (index <= 0) return SOURCE_DYNAMIC;
        if (index == 1) return SOURCE_DEFAULT;
        if (index >= PRESETS.length + 2) return SOURCE_CUSTOM;
        return PRESETS[index - 2].sourceKey();
    }

    public static int indexForSource(String source) {
        if (SOURCE_DEFAULT.equals(source)) return 1;
        if (SOURCE_CUSTOM.equals(source)) return PRESETS.length + 2;
        if (source != null && source.startsWith(SOURCE_PRESET_PREFIX)) {
            String id = source.substring(SOURCE_PRESET_PREFIX.length());
            for (int i = 0; i < PRESETS.length; i++) {
                if (PRESETS[i].id.equals(id)) return i + 2;
            }
        }
        return 0;
    }
}
