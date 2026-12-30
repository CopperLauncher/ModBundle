package com.maxjubayeryt.modbundle.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * File-based worlds/datapacks/screenshots handling for a ModBundle instance
 * folder. ModBundle instances are plain folders (unlike a launcher with its
 * own instance store), so every method takes the instance's game directory
 * and derives saves/, screenshots/ and a world's datapacks/ folder from it.
 * SAF (content://) instances without a resolvable file path simply get no
 * File here, and the UI says so instead of failing quietly.
 */
public final class WorldFileUtils {
    public static final String LEVEL_DAT = "level.dat";

    private WorldFileUtils() {}

    @NonNull public static File savesDir(@NonNull File gameDir) { return new File(gameDir, "saves"); }
    @NonNull public static File screenshotsDir(@NonNull File gameDir) { return new File(gameDir, "screenshots"); }
    @NonNull public static File datapacksDir(@NonNull File gameDir, @NonNull String world) {
        return new File(new File(savesDir(gameDir), world), "datapacks");
    }

    /** Worlds in saves/, most recently played first. A world is a folder holding level.dat. */
    @NonNull
    public static File[] listWorlds(@NonNull File gameDir) {
        File[] worlds = savesDir(gameDir).listFiles(f -> f.isDirectory() && new File(f, LEVEL_DAT).isFile());
        if (worlds == null) return new File[0];
        Arrays.sort(worlds, (a, b) -> Long.compare(
                new File(b, LEVEL_DAT).lastModified(), new File(a, LEVEL_DAT).lastModified()));
        return worlds;
    }

    /** Screenshot images, newest first. */
    @NonNull
    public static File[] listScreenshots(@NonNull File gameDir) {
        File[] files = screenshotsDir(gameDir).listFiles(f -> {
            if (!f.isFile()) return false;
            String n = f.getName().toLowerCase(Locale.ROOT);
            return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp");
        });
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    public static long folderSize(@Nullable File folder) {
        if (folder == null || !folder.exists()) return 0;
        if (folder.isFile()) return folder.length();
        long total = 0;
        File[] children = folder.listFiles();
        if (children != null) for (File c : children) total += folderSize(c);
        return total;
    }

    public static boolean deleteRecursively(@Nullable File target) {
        if (target == null || !target.exists()) return true;
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) for (File c : children) deleteRecursively(c);
        }
        return target.delete();
    }

    public static boolean hasExtension(@NonNull String name, @NonNull String ext) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(ext) || n.endsWith(ext + ".disabled");
    }

    @NonNull
    public static String sanitizeName(@Nullable String name) {
        String clean = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (clean.startsWith(".")) clean = clean.substring(1);
        return clean.isEmpty() ? "World" : clean;
    }

    @NonNull
    public static File uniqueDirectory(@NonNull File parent, @NonNull String name) {
        File candidate = new File(parent, name);
        int count = 1;
        while (candidate.exists()) candidate = new File(parent, name + " (" + count++ + ")");
        return candidate;
    }

    /** Zips a world folder itself (skipping the game's session.lock) for export/share. */
    public static void zipFolder(@NonNull File folder, @NonNull File zipOut) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(zipOut))) {
            zipInto(zip, folder, folder.getName() + "/");
        }
    }

    private static void zipInto(ZipOutputStream zip, File folder, String prefix) throws IOException {
        File[] children = folder.listFiles();
        if (children == null) return;
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (child.isDirectory()) {
                zip.putNextEntry(new ZipEntry(prefix + child.getName() + "/"));
                zip.closeEntry();
                zipInto(zip, child, prefix + child.getName() + "/");
            } else if (!child.getName().equals("session.lock")) {
                zip.putNextEntry(new ZipEntry(prefix + child.getName()));
                try (InputStream in = new FileInputStream(child)) { copy(in, zip); }
                zip.closeEntry();
            }
        }
    }

    /**
     * Extracts a world zip into saves/: finds the shallowest folder holding
     * level.dat and extracts from there, so both "World/level.dat" and
     * "level.dat at zip root" zips import correctly. Zip-slip entries are rejected.
     */
    @NonNull
    public static File extractWorldZip(@NonNull File zipFile, @NonNull File saves, @NonNull String fallback) throws IOException {
        try (ZipFile zip = new ZipFile(zipFile)) {
            String root = null;
            int bestDepth = Integer.MAX_VALUE;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = normalize(e.getName());
                if (e.isDirectory() || name.startsWith("__MACOSX/")) continue;
                if (!name.equals(LEVEL_DAT) && !name.endsWith("/" + LEVEL_DAT)) continue;
                String r = name.substring(0, name.length() - LEVEL_DAT.length());
                int depth = r.split("/", -1).length;
                if (depth < bestDepth) { bestDepth = depth; root = r; }
            }
            if (root == null) throw new IOException("No level.dat in this zip — not a world");
            String name = fallback;
            if (!root.isEmpty()) {
                String trimmed = root.substring(0, root.length() - 1);
                name = trimmed.substring(trimmed.lastIndexOf('/') + 1);
            }
            if (!saves.exists()) saves.mkdirs();
            File dest = uniqueDirectory(saves, sanitizeName(name));
            if (!dest.mkdirs()) throw new IOException("Could not create world folder");
            String destPath = dest.getCanonicalPath() + File.separator;
            try {
                Enumeration<? extends ZipEntry> again = zip.entries();
                while (again.hasMoreElements()) {
                    ZipEntry e = again.nextElement();
                    String entryName = normalize(e.getName());
                    if (!entryName.startsWith(root) || entryName.startsWith("__MACOSX/")) continue;
                    String rel = entryName.substring(root.length());
                    if (rel.isEmpty()) continue;
                    File out = new File(dest, rel);
                    if (!out.getCanonicalPath().startsWith(destPath)) throw new IOException("Unsafe path in zip");
                    if (e.isDirectory()) { out.mkdirs(); continue; }
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (InputStream in = zip.getInputStream(e); OutputStream os = new FileOutputStream(out)) {
                        copy(in, os);
                    }
                }
            } catch (IOException | RuntimeException ex) {
                deleteRecursively(dest);
                throw ex;
            }
            return dest;
        }
    }

    private static String normalize(String name) {
        String n = name.replace('\\', '/');
        while (n.startsWith("/")) n = n.substring(1);
        return n;
    }

    public static void copy(@NonNull InputStream in, @NonNull OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int read;
        while ((read = in.read(buf)) != -1) out.write(buf, 0, read);
        out.flush();
    }
}
