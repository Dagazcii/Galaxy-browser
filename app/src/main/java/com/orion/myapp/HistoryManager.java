package com.orion.myapp;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Historial de navegación persistente (últimas N entradas, más recientes primero).
 */
public final class HistoryManager {

    public static final String PREFS = "orion_prefs";
    public static final String KEY_HISTORY = "history_v1";
    private static final int MAX_ENTRIES = 200;

    // Un solo hilo en segundo plano: las escrituras del historial salen en orden y no bloquean la UI.
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "history-io");
                    t.setDaemon(true);
                    return t;
                }
            });

    private final Activity activity;

    public HistoryManager(Activity activity) {
        this.activity = activity;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    public JSONArray load() {
        try {
            return new JSONArray(prefs().getString(KEY_HISTORY, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    /** Añade o actualiza una visita (sube al principio si ya existía la misma URL). */
    public void add(String title, String url) {
        IO.execute(new Runnable() {
            @Override public void run() { add_sync(title, url); }
        });
    }

    private void add_sync(String title, String url) {
        if (url == null || url.isEmpty()) return;
        if (url.startsWith("about:") || url.startsWith("data:")) return;

        JSONArray current = load();
        JSONArray next = new JSONArray();
        try {
            JSONObject entry = new JSONObject();
            entry.put("title", title == null || title.isEmpty() ? url : title);
            entry.put("url", url);
            entry.put("ts", System.currentTimeMillis());
            next.put(entry);

            for (int i = 0; i < current.length(); i++) {
                JSONObject o = current.optJSONObject(i);
                if (o == null) continue;
                if (url.equals(o.optString("url"))) continue; // dedupe
                next.put(o);
                if (next.length() >= MAX_ENTRIES) break;
            }
            prefs().edit().putString(KEY_HISTORY, next.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public void clear() {
        IO.execute(new Runnable() {
            @Override public void run() { clear_sync(); }
        });
    }

    private void clear_sync() {
        prefs().edit().putString(KEY_HISTORY, "[]").apply();
    }

    public void remove(String url) {
        IO.execute(new Runnable() {
            @Override public void run() { remove_sync(url); }
        });
    }

    private void remove_sync(String url) {
        if (url == null) return;
        JSONArray current = load();
        JSONArray kept = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject o = current.optJSONObject(i);
            if (o == null) continue;
            if (!url.equals(o.optString("url"))) kept.put(o);
        }
        prefs().edit().putString(KEY_HISTORY, kept.toString()).apply();
    }
}
