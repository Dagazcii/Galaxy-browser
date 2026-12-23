package com.orion.myapp;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * Permisos por origen (https://ejemplo.com): geolocalización, cámara, micrófono.
 * Valores: "ask" (defecto), "allow", "deny".
 */
public final class SitePermissionsManager {

    public static final String PREFS = "orion_prefs";
    public static final String KEY = "site_permissions_v1";

    public static final String GEO = "geo";
    public static final String CAMERA = "camera";
    public static final String MICROPHONE = "microphone";

    public static final String ASK = "ask";
    public static final String ALLOW = "allow";
    public static final String DENY = "deny";

    private final Activity activity;

    public SitePermissionsManager(Activity activity) {
        this.activity = activity;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private JSONObject root() {
        try {
            return new JSONObject(prefs().getString(KEY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private void save(JSONObject o) {
        prefs().edit().putString(KEY, o.toString()).apply();
    }

    public static String originOf(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            String scheme = u.getScheme();
            String host = u.getHost();
            if (scheme == null || host == null) return "";
            int port = u.getPort();
            if (port > 0 && port != 80 && port != 443) {
                return scheme + "://" + host + ":" + port;
            }
            return scheme + "://" + host;
        } catch (Exception e) {
            return "";
        }
    }

    public String get(String origin, String type) {
        if (origin == null || origin.isEmpty()) return ASK;
        JSONObject root = root();
        JSONObject site = root.optJSONObject(origin);
        if (site == null) return ASK;
        return site.optString(type, ASK);
    }

    public void set(String origin, String type, String value) {
        if (origin == null || origin.isEmpty()) return;
        try {
            JSONObject root = root();
            JSONObject site = root.optJSONObject(origin);
            if (site == null) site = new JSONObject();
            site.put(type, value);
            root.put(origin, site);
            save(root);
        } catch (Exception ignored) {
        }
    }

    public void clearAll() {
        prefs().edit().putString(KEY, "{}").apply();
    }
}
