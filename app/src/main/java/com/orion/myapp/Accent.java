package com.orion.myapp;

import android.app.Activity;
import android.content.Context;
import android.content.res.TypedArray;

/**
 * Color de acento elegido en Personalización. Se aplica como estilo de tema
 * (atributo orionAccent) sobre cada actividad, antes de inflar sus vistas.
 */
final class Accent {

    static final String[] KEYS = {"red", "blue", "amber", "sky"};
    static final String[] NAMES = {"Rojo", "Azul", "Ámbar", "Celeste"};
    private static final int DEFAULT_COLOR = 0xFFD9202B;

    private Accent() {}

    static String current(Context c) {
        return AppPrefs.get(c).getString(AppPrefs.ACCENT, "red");
    }

    static void apply(Activity a) {
        a.getTheme().applyStyle(styleFor(current(a)), true);
    }

    static int color(Context c) {
        TypedArray ta = c.getTheme().obtainStyledAttributes(new int[]{R.attr.orionAccent});
        try {
            return ta.getColor(0, DEFAULT_COLOR);
        } finally {
            ta.recycle();
        }
    }

    private static int styleFor(String key) {
        if ("blue".equals(key)) return R.style.Accent_Blue;
        if ("amber".equals(key)) return R.style.Accent_Amber;
        if ("sky".equals(key)) return R.style.Accent_Sky;
        return R.style.Accent_Red;
    }
}
