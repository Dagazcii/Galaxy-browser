package com.orion.myapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Aplica el tema elegido en Personalización (Automático / Claro / Oscuro).
 * Sobrescribe el uiMode del contexto base, de modo que Android elige
 * values/ o values-night/ según la preferencia y no según el sistema.
 */
final class ThemeHelper {

    static final String KEY_THEME = "theme";
    static final String VALUE_AUTO = "auto";
    static final String VALUE_LIGHT = "light";
    static final String VALUE_DARK = "dark";

    private ThemeHelper() {}

    static Context wrap(Context base) {
        SharedPreferences prefs =
                base.getSharedPreferences(BackgroundManager.PREFS, Context.MODE_PRIVATE);
        String mode = prefs.getString(KEY_THEME, VALUE_AUTO);
        if (VALUE_AUTO.equals(mode)) return base;

        boolean dark = VALUE_DARK.equals(mode);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(config);
    }
}
