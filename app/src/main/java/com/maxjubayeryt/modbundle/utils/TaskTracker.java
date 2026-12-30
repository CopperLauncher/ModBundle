package com.maxjubayeryt.modbundle.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of background tasks that are currently running (searches, downloads,
 * list loads, update checks), shown by the top-right task pill in MainActivity.
 * Tasks are keyed by a caller-chosen token; ending a token removes it. Progress
 * is optional (-1 = unknown, spinner only). Listeners run on the thread that
 * reports the change, so UI listeners should post to their handler.
 */
public final class TaskTracker {
    private TaskTracker() {}

    public interface Listener { void onTasksChanged(); }

    private static final Map<String, String> LABELS = new LinkedHashMap<>();
    private static final Map<String, Integer> PROGRESS = new LinkedHashMap<>();
    private static final List<Listener> LISTENERS = new ArrayList<>();

    public static String newToken(@NonNull String prefix) {
        return prefix + "-" + System.nanoTime();
    }

    public static void begin(@NonNull String token, @NonNull String label) {
        synchronized (TaskTracker.class) {
            LABELS.put(token, label);
            PROGRESS.put(token, -1);
        }
        notifyListeners();
    }

    public static void update(@NonNull String token, int progress, @Nullable String label) {
        synchronized (TaskTracker.class) {
            if (!LABELS.containsKey(token)) return;
            PROGRESS.put(token, progress);
            if (label != null && !label.isEmpty()) LABELS.put(token, label);
        }
        notifyListeners();
    }

    public static void end(@NonNull String token) {
        synchronized (TaskTracker.class) {
            LABELS.remove(token);
            PROGRESS.remove(token);
        }
        notifyListeners();
    }

    public static synchronized int count() { return LABELS.size(); }

    /** Snapshot of running tasks as display strings (label, plus progress when known). */
    @NonNull
    public static synchronized java.util.List<String> snapshotLabels() {
        java.util.List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : LABELS.entrySet()) {
            Integer progress = PROGRESS.get(e.getKey());
            out.add(progress != null && progress >= 0 ? e.getValue() + " · " + progress + "%" : e.getValue());
        }
        return out;
    }

    @Nullable public static synchronized String latestLabel() {
        String last = null;
        for (String v : LABELS.values()) last = v;
        return last;
    }

    public static synchronized int latestProgress() {
        Integer last = -1;
        for (Integer v : PROGRESS.values()) last = v;
        return last != null ? last : -1;
    }

    public static void addListener(@NonNull Listener listener) {
        synchronized (TaskTracker.class) {
            if (!LISTENERS.contains(listener)) LISTENERS.add(listener);
        }
    }

    public static void removeListener(@NonNull Listener listener) {
        synchronized (TaskTracker.class) { LISTENERS.remove(listener); }
    }

    private static void notifyListeners() {
        List<Listener> copy;
        synchronized (TaskTracker.class) { copy = new ArrayList<>(LISTENERS); }
        for (Listener l : copy) {
            try { l.onTasksChanged(); } catch (Throwable ignored) {}
        }
    }
}
