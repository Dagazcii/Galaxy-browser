package com.orion.myapp;

import android.content.Context;
import android.content.SharedPreferences;

/** Claves de preferencias de personalización (comparten archivo con el resto de la app). */
final class AppPrefs {
    static final String ACCENT = "accent";
    static final String NAV_TOP = "nav_top";
    static final String TEXT_ZOOM = "text_zoom";
    static final String BANG = "bang_search";
    static final String HOME_SHORTCUTS = "home_shortcuts";
    static final String HIDE_ON_SCROLL = "hide_on_scroll";
    static final String TAB_COLUMNS = "tab_columns";

    private AppPrefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences(BackgroundManager.PREFS, Context.MODE_PRIVATE);
    }
}
