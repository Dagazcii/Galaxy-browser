package com.orion.myapp;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;

import androidx.core.content.ContextCompat;

/**
 * Fondos compartidos del estilo manga: tarjetas y botones con borde de tinta y sombra dura.
 * Los que llevan el color de acento se generan por código con Accent.color(), así funcionan
 * también dentro de diálogos (que no heredan el tema de la app).
 */
final class MangaUi {

    private MangaUi() {}

    static Drawable cardBackground(Context c) {
        return ContextCompat.getDrawable(c, R.drawable.bg_manga_card);
    }

    static Drawable buttonBackground(Context c, boolean filled) {
        if (!filled) return ContextCompat.getDrawable(c, R.drawable.bg_manga_button);
        return block(c, color(c, R.color.shadow), Accent.color(c), color(c, R.color.outline));
    }

    // Chip de la pestaña activa: relleno suave con borde y sombra del acento
    static Drawable chipSelected(Context c) {
        int accent = Accent.color(c);
        return block(c, accent, color(c, R.color.primary_container), accent);
    }

    // Pista del interruptor: acento cuando está activado, gris cuando no
    static Drawable switchTrack(Context c) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_checked}, track(c, Accent.color(c)));
        s.addState(new int[]{}, track(c, color(c, R.color.outline)));
        return s;
    }

    private static Drawable track(Context c, int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, 14));
        g.setSize(dp(c, 40), dp(c, 20));
        return g;
    }

    // Bloque con sombra dura abajo a la derecha, igual que bg_manga_card
    private static Drawable block(Context c, int shadow, int fill, int stroke) {
        float r = dp(c, 4);
        GradientDrawable sh = new GradientDrawable();
        sh.setColor(shadow);
        sh.setCornerRadius(r);
        GradientDrawable card = new GradientDrawable();
        card.setColor(fill);
        card.setCornerRadius(r);
        card.setStroke(dp(c, 2), stroke);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{sh, card});
        ld.setLayerInset(0, dp(c, 3), dp(c, 3), 0, 0);
        ld.setLayerInset(1, 0, 0, dp(c, 3), dp(c, 3));
        return ld;
    }

    private static int color(Context c, int res) {
        return ContextCompat.getColor(c, res);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
