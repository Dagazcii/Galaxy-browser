package com.orion.myapp;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * Gestiona favoritos (carga, añadir, renombrar, mover y eliminar) sobre SharedPreferences.
 */
public final class FavoritesManager {

    public static final String PREFS = "orion_prefs";
    public static final String KEY_FAVS = "favorites";

    private final Activity activity;

    public FavoritesManager(Activity activity) {
        this.activity = activity;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    public JSONArray load() {
        try {
            return new JSONArray(prefs().getString(KEY_FAVS, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    public boolean isFavorite(String url) {
        JSONArray favs = load();
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o != null && url.equals(o.optString("url"))) return true;
        }
        return false;
    }

    public void save(String title, String url) {
        JSONArray favs = load();
        JSONArray kept = new JSONArray();
        boolean found = false;
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o == null) continue;
            if (url.equals(o.optString("url"))) {
                found = true;
                try { o.put("title", title); } catch (JSONException e) {}
            }
            kept.put(o);
        }
        if (!found) {
            try {
                JSONObject o = new JSONObject();
                o.put("title", title);
                o.put("url", url);
                kept.put(o);
            } catch (JSONException e) {}
        }
        prefs().edit().putString(KEY_FAVS, kept.toString()).apply();
    }

    public void rename(String url, String newTitle) {
        JSONArray favs = load();
        JSONArray kept = new JSONArray();
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o == null) continue;
            if (url.equals(o.optString("url"))) {
                try { o.put("title", newTitle); } catch (JSONException e) {}
            }
            kept.put(o);
        }
        prefs().edit().putString(KEY_FAVS, kept.toString()).apply();
    }

    public void moveUp(int index) {
        JSONArray favs = load();
        if (index <= 0 || index >= favs.length()) return;
        List<JSONObject> list = new java.util.ArrayList<>();
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o != null) list.add(o);
        }
        JSONObject tmp = list.get(index);
        list.set(index, list.get(index - 1));
        list.set(index - 1, tmp);
        JSONArray kept = new JSONArray();
        for (JSONObject o : list) kept.put(o);
        prefs().edit().putString(KEY_FAVS, kept.toString()).apply();
    }

    public void remove(String url) {
        JSONArray favs = load();
        JSONArray kept = new JSONArray();
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o == null || !url.equals(o.optString("url"))) {
                if (o != null) kept.put(o);
            }
        }
        prefs().edit().putString(KEY_FAVS, kept.toString()).apply();
    }

    public boolean removeIfPresent(String url) {
        JSONArray favs = load();
        JSONArray kept = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o == null) continue;
            if (url.equals(o.optString("url"))) {
                removed = true;
            } else {
                kept.put(o);
            }
        }
        if (removed) {
            prefs().edit().putString(KEY_FAVS, kept.toString()).apply();
        }
        return removed;
    }
}
