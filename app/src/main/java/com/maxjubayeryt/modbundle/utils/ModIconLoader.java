package com.maxjubayeryt.modbundle.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.documentfile.provider.DocumentFile;

import com.maxjubayeryt.modbundle.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loads embedded content icons (mod jars, pack.png) with a filename-keyed
 * memory + disk cache, falling back to a Modrinth/CurseForge lookup by file
 * hash. The cache key is the lower-case file name (without a trailing
 * ".disabled") plus the file size, so toggling a mod reuses its icon and an
 * updated file with a different size re-extracts instead of showing stale art.
 */
public class ModIconLoader {

    public enum FileType { MOD, RESOURCEPACK, SHADER }

    private static final long NO_ICON_RETRY_MS = 60_000L;
    private static final java.util.Map<String, Long> sNoRemoteIcon = new java.util.concurrent.ConcurrentHashMap<>();
    private static final ContentUpdateChecker sUpdateChecker = new ContentUpdateChecker();
    private static final java.util.concurrent.ExecutorService sIconExecutor =
            java.util.concurrent.Executors.newFixedThreadPool(3);

    private static final LruCache<String, Bitmap> sMemoryCache = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private static String cacheKey(FileType type, String fileName, long size) {
        String name = fileName == null ? "" : fileName.toLowerCase(java.util.Locale.US);
        if (name.endsWith(".disabled")) name = name.substring(0, name.length() - ".disabled".length());
        return type.name() + ":" + name + ":" + size;
    }

    private static java.io.File diskCacheFile(Context ctx, String key) {
        String safe = key.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > 120) safe = safe.substring(0, 120);
        return new java.io.File(new java.io.File(ctx.getCacheDir(), "icon_cache"), safe + ".png");
    }

    private static Bitmap readDiskCache(Context ctx, String key) {
        try {
            java.io.File f = diskCacheFile(ctx, key);
            if (f.isFile()) return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable ignored) {}
        return null;
    }

    private static void putCache(Context ctx, String key, Bitmap bmp) {
        if (bmp == null) return;
        sMemoryCache.put(key, bmp);
        try {
            java.io.File f = diskCacheFile(ctx, key);
            java.io.File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Throwable ignored) {}
    }

    /** Load icon from a File path, falling back to Modrinth/CurseForge if there's no embedded one. */
    public static void load(Context ctx, java.io.File file, FileType type, ImageView target) {
        final String key = cacheKey(type, file.getName(), file.length());
        Bitmap hit = sMemoryCache.get(key);
        if (hit != null) { postBitmap(target, hit); return; }
        sIconExecutor.execute(() -> {
            try {
                Bitmap bmp = readDiskCache(ctx, key);
                if (bmp != null) { sMemoryCache.put(key, bmp); postBitmap(target, bmp); return; }
                bmp = extractIcon(ctx, new java.io.FileInputStream(file), type, file.getName());
                if (bmp != null) {
                    putCache(ctx, key, bmp);
                    postBitmap(target, bmp);
                } else {
                    tryRemoteIcon(ctx, key, file.getAbsolutePath(), target, type,
                            cb -> sUpdateChecker.checkIcon(file, cb));
                }
            } catch (Throwable e) {
                setDefault(ctx, target, type);
            }
        });
    }

    /** Load icon from a SAF DocumentFile, falling back to Modrinth/CurseForge if there's no embedded one. */
    public static void load(Context ctx, DocumentFile file, FileType type, ImageView target) {
        long size = 0;
        try { size = file.length(); } catch (Throwable ignored) {}
        final String key = cacheKey(type, file.getName(), size);
        Bitmap hit = sMemoryCache.get(key);
        if (hit != null) { postBitmap(target, hit); return; }
        final long sizeFinal = size;
        sIconExecutor.execute(() -> {
            try {
                Bitmap bmp = readDiskCache(ctx, key);
                if (bmp != null) { sMemoryCache.put(key, bmp); postBitmap(target, bmp); return; }
                InputStream is = ctx.getContentResolver().openInputStream(file.getUri());
                if (is == null) { setDefault(ctx, target, type); return; }
                String name = file.getName() != null ? file.getName() : "";
                bmp = extractIcon(ctx, is, type, name);
                if (bmp != null) {
                    putCache(ctx, key, bmp);
                    postBitmap(target, bmp);
                } else {
                    tryRemoteIcon(ctx, key, file.getUri().toString(), target, type,
                            cb -> sUpdateChecker.checkIcon(ctx, file, cb));
                }
            } catch (Throwable e) {
                setDefault(ctx, target, type);
            }
        });
    }

    private interface CheckInvoker { void invoke(ContentUpdateChecker.IconUrlCallback cb); }

    private static void tryRemoteIcon(Context ctx, String cacheKey, String tag, ImageView target, FileType type, CheckInvoker invoker) {
        Long failedAt = sNoRemoteIcon.get(tag);
        if (failedAt != null && System.currentTimeMillis() - failedAt < NO_ICON_RETRY_MS) { setDefault(ctx, target, type); return; }
        invoker.invoke(iconUrl -> {
            if (iconUrl == null || iconUrl.isEmpty()) {
                sNoRemoteIcon.put(tag, System.currentTimeMillis());
                setDefault(ctx, target, type);
                return;
            }
            sNoRemoteIcon.remove(tag);
            RemoteIconCache.get(ctx).getIcon(tag, iconUrl, bitmap -> {
                if (bitmap != null) {
                    putCache(ctx, cacheKey, bitmap);
                    target.setImageBitmap(bitmap);
                } else { sNoRemoteIcon.put(tag, System.currentTimeMillis()); setDefault(ctx, target, type); }
            });
        });
    }

    private static void postBitmap(ImageView target, Bitmap bmp) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> target.setImageBitmap(bmp));
    }

    private static Bitmap extractIcon(Context ctx, InputStream inputStream, FileType type, String fileName) {
        try (ZipInputStream zip = new ZipInputStream(inputStream)) {
            if (type == FileType.SHADER) return null;

            if (type == FileType.RESOURCEPACK) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if ("pack.png".equals(entry.getName())) {
                        return BitmapFactory.decodeStream(zip);
                    }
                    zip.closeEntry();
                }
                return null;
            }

            // Streaming pass: stop as soon as the declared icon is found, and only
            // retain a couple of fallback candidates instead of every PNG in the jar
            // (the old version read all of them into memory on every bind).
            String iconPath = null;
            byte[] fallback = null;
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String entryName = entry.getName();
                if ("fabric.mod.json".equals(entryName)) {
                    String json = new String(readBytes(zip), "UTF-8");
                    iconPath = extractFabricIcon(json);
                } else if ("META-INF/mods.toml".equals(entryName) || "META-INF/neoforge.mods.toml".equals(entryName)) {
                    String toml = new String(readBytes(zip), "UTF-8");
                    if (iconPath == null) iconPath = extractForgeIcon(toml);
                } else if (entryName.endsWith(".png")) {
                    String wanted = iconPath != null && iconPath.startsWith("/") ? iconPath.substring(1) : iconPath;
                    if (wanted != null && wanted.equals(entryName)) {
                        return BitmapFactory.decodeStream(zip);
                    }
                    if (fallback == null && (entryName.equals("icon.png")
                            || entryName.equals("assets/icon.png")
                            || entryName.equals("logo.png")
                            || entryName.startsWith("assets/"))) {
                        fallback = readBytes(zip);
                    }
                }
                zip.closeEntry();
            }
            if (iconPath != null) {
                String wanted = iconPath.startsWith("/") ? iconPath.substring(1) : iconPath;
                // The declared icon may have been stepped over before its path was
                // known; only the retained fallback can still be it.
                if (fallback != null && wanted != null) return BitmapFactory.decodeByteArray(fallback, 0, fallback.length);
            }
            if (fallback != null) return BitmapFactory.decodeByteArray(fallback, 0, fallback.length);
        } catch (Exception e) {
            // ignore
        }
        return null;
    }

    private static String extractFabricIcon(String json) {
        try {
            int idx = json.indexOf("\"icon\"");
            if (idx == -1) return null;
            int colon = json.indexOf(":", idx);
            int start = json.indexOf("\"", colon) + 1;
            int end = json.indexOf("\"", start);
            return json.substring(start, end);
        } catch (Exception e) { return null; }
    }

    private static String extractForgeIcon(String toml) {
        try {
            int idx = toml.indexOf("logoFile");
            if (idx == -1) return null;
            int eq = toml.indexOf("=", idx);
            int start = toml.indexOf("\"", eq) + 1;
            int end = toml.indexOf("\"", start);
            return toml.substring(start, end);
        } catch (Exception e) { return null; }
    }

    private static byte[] readBytes(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int read;
        while ((read = is.read(buf)) != -1) bos.write(buf, 0, read);
        return bos.toByteArray();
    }

    private static void setDefault(Context ctx, ImageView target, FileType type) {
        // Every content type uses the standard mod placeholder; the old per-type
        // shader/resource-pack placeholders were inconsistent and harder to read.
        int res = R.drawable.ic_mod_default;
        int tint = com.google.android.material.color.MaterialColors.getColor(
                target, com.google.android.material.R.attr.colorPrimary);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            target.setImageResource(res);
            target.setColorFilter(tint);
        });
    }
}
