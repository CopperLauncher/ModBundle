package com.maxjubayeryt.modbundle.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;

public class PrefManager {
    private static final String PREFS = "cuinstaller_prefs";
    private static final String KEY_INSTANCE_URI = "instance_folder_uri";
    private static final String KEY_GAME_VER     = "game_version";
    private static final String KEY_LOADER       = "mod_loader";

    private final SharedPreferences prefs;

    public PrefManager(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Save the instance root folder URI (e.g. .minecraft or instance root) */
    public void saveInstanceUri(Uri uri) {
        if (uri == null) {
            prefs.edit().remove(KEY_INSTANCE_URI).apply();
            return;
        }
        prefs.edit().putString(KEY_INSTANCE_URI, uri.toString()).apply();
    }

    public Uri getInstanceUri() {
        String s = prefs.getString(KEY_INSTANCE_URI, null);
        // migrate old key
        if (s == null) s = prefs.getString("mods_folder_uri", null);
        return s != null ? Uri.parse(s) : null;
    }

    @Deprecated
    public void saveFilters(String gameVersion, String loader) {
        prefs.edit().putString(KEY_GAME_VER, gameVersion).putString(KEY_LOADER, loader).apply();
    }

    public String getGameVersion() { return prefs.getString(KEY_GAME_VER, ""); }
    public String getLoader()      { return prefs.getString(KEY_LOADER, ""); }
    public boolean hasInstanceFolder() { return getInstanceUri() != null; }
    @Deprecated
    public boolean hasModsFolder() { return hasInstanceFolder(); }

    private static final String KEY_THEME_MODE = "theme_mode";
    /** 0 = System Default, 1 = Light, 2 = Dark */
    public void saveThemeMode(int mode) { prefs.edit().putInt(KEY_THEME_MODE, mode).apply(); }
    public int getThemeMode() { return prefs.getInt(KEY_THEME_MODE, 2); } // default: Dark, matching the app's prior forced-dark behavior

    private static final String KEY_COLOR_PRESET = "color_preset";
    private static final String KEY_USE_DYNAMIC_COLOR = "use_dynamic_color";
    private static final String KEY_COLOR_SOURCE = "color_source";
    private static final String KEY_CUSTOM_COLOR = "theme_custom_color";
    private static final String KEY_CUSTOM_LIGHTNESS = "theme_custom_lightness";
    private static final String KEY_CUSTOM_DARKNESS = "theme_custom_darkness";

    /**
     * Color source: "dynamic" (Material You), "default" (ModBundle scheme),
     * "preset_&lt;id&gt;" (see ThemeManager.PRESETS) or "custom" (user color).
     * Migrates the old dynamic-on/off + 5-preset keys on first read.
     */
    public String getColorSource() {
        String s = prefs.getString(KEY_COLOR_SOURCE, null);
        if (s != null) return s;
        boolean dynamic = getUseDynamicColor();
        int oldPreset = prefs.getInt(KEY_COLOR_PRESET, 0);
        if (dynamic && android.os.Build.VERSION.SDK_INT >= 31 && oldPreset == 0) s = "dynamic";
        else if (oldPreset == 1) s = "preset_ocean";
        else if (oldPreset == 2) s = "preset_forest";
        else if (oldPreset == 3) s = "preset_copper";
        else if (oldPreset == 4) s = "preset_rose";
        else s = dynamic ? "dynamic" : "default";
        prefs.edit().putString(KEY_COLOR_SOURCE, s).apply();
        return s;
    }
    public void saveColorSource(String source) { prefs.edit().putString(KEY_COLOR_SOURCE, source).apply(); }

    public int getCustomColor() { return prefs.getInt(KEY_CUSTOM_COLOR, 0xFF1976D2); }
    public void saveCustomColor(int color) { prefs.edit().putInt(KEY_CUSTOM_COLOR, color).apply(); }
    /** -2 (deeper accent) to 2 (lighter), 0 is the plain generated scheme. */
    public int getCustomLightness() { return prefs.getInt(KEY_CUSTOM_LIGHTNESS, 0); }
    public void saveCustomLightness(int v) { prefs.edit().putInt(KEY_CUSTOM_LIGHTNESS, v).apply(); }
    /** 0 (plain backgrounds) to 4 (darkest / near-black). */
    public int getCustomDarkness() { return prefs.getInt(KEY_CUSTOM_DARKNESS, 0); }
    public void saveCustomDarkness(int v) { prefs.edit().putInt(KEY_CUSTOM_DARKNESS, v).apply(); }

    /** Legacy mapping kept for older callers: 0 = Purple/default, 1 = Blue, 2 = Green, 3 = Orange, 4 = Pink. */
    public void saveColorPreset(int preset) {
        String[] map = {"default", "preset_ocean", "preset_forest", "preset_copper", "preset_rose"};
        saveColorSource(preset >= 0 && preset < map.length ? map[preset] : "default");
    }
    public int getColorPreset() {
        switch (getColorSource()) {
            case "preset_ocean": return 1;
            case "preset_forest": return 2;
            case "preset_copper": return 3;
            case "preset_rose": return 4;
            default: return 0;
        }
    }
    /** Whether to follow the device wallpaper's colors (Android 12+ only). */
    public void saveUseDynamicColor(boolean use) {
        prefs.edit().putBoolean(KEY_USE_DYNAMIC_COLOR, use).apply();
        saveColorSource(use ? "dynamic" : "default");
    }
    public boolean getUseDynamicColor() { return prefs.getBoolean(KEY_USE_DYNAMIC_COLOR, true); }
}
