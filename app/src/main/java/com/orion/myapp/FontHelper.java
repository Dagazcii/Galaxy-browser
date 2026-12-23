package com.orion.myapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/** Fuente elegida en Personalización, aplicada a todas las vistas de texto. */
final class FontHelper {

    static final String KEY_FONT = "font";
    static final String SYSTEM = "system";

    static final String[] KEYS = {SYSTEM, "tbj", "mojangles", "retro"};
    static final String[] NAMES = {"Sistema", "TBJ Black Gold Mini", "Mojangles", "Retro Space"};
    private static final String[] FILES = {null, "fonts/tbj_black_gold.ttf", "fonts/mojangles.otf", "fonts/retro_space.ttf"};

    private static final Map<String, Typeface> CACHE = new HashMap<>();

    private FontHelper() {}

    static String current(Context c) {
        SharedPreferences prefs = c.getSharedPreferences(BackgroundManager.PREFS, Context.MODE_PRIVATE);
        return prefs.getString(KEY_FONT, SYSTEM);
    }

    static int indexOf(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return 0;
    }

    /** Devuelve la fuente de la clave, o null si es "Sistema" o no se pudo cargar. */
    static Typeface typeface(Context c, String key) {
        int i = indexOf(key);
        if (i == 0) return null;
        Typeface t = CACHE.get(key);
        if (t == null) {
            try {
                t = Typeface.createFromAsset(c.getAssets(), FILES[i]);
                CACHE.put(key, t);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return t;
    }

    /** Aplica la fuente elegida a todo el árbol de vistas, conservando negrita y cursiva. */
    static void apply(Context c, View root) {
        if (root == null) return;
        walk(root, typeface(c, current(c)));
    }

    private static void walk(View v, Typeface face) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            Typeface current = tv.getTypeface();
            int style = current != null ? current.getStyle() : Typeface.NORMAL;
            Typeface target = face != null ? face : Typeface.create(Typeface.DEFAULT, style);
            if (target != current) tv.setTypeface(target, style);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), face);
        }
    }
}
