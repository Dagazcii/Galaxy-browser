package com.orion.myapp;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Registro local de descargas iniciadas desde Orion.
 */
public final class DownloadsTracker {

    public static final String PREFS = "orion_prefs";
    public static final String KEY = "downloads_v1";
    private static final int MAX = 100;

    private final android.content.Context activity;

    public DownloadsTracker(android.content.Context activity) {
        this.activity = activity;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    public JSONArray load() {
        try {
            return new JSONArray(prefs().getString(KEY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public void add(String fileName, String url, long downloadId) {
        try {
            JSONArray cur = load();
            JSONArray next = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("name", fileName == null ? "archivo" : fileName);
            o.put("url", url == null ? "" : url);
            o.put("id", downloadId);
            o.put("ts", System.currentTimeMillis());
            next.put(o);
            for (int i = 0; i < cur.length() && next.length() < MAX; i++) {
                next.put(cur.get(i));
            }
            prefs().edit().putString(KEY, next.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void removeAt(int index) {
        try {
            JSONArray cur = load();
            if (index < 0 || index >= cur.length()) return;
            JSONArray next = new JSONArray();
            for (int i = 0; i < cur.length(); i++) {
                if (i != index) next.put(cur.get(i));
            }
            prefs().edit().putString(KEY, next.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void removeById(long downloadId) {
        try {
            JSONArray cur = load();
            JSONArray next = new JSONArray();
            for (int i = 0; i < cur.length(); i++) {
                JSONObject o = cur.optJSONObject(i);
                if (o == null) continue;
                if (o.optLong("id", -1) != downloadId) next.put(o);
            }
            prefs().edit().putString(KEY, next.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void clear() {
        prefs().edit().putString(KEY, "[]").apply();
    }
}
