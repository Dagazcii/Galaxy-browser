package com.orion.myapp;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * Hoja inferior al estilo Material 3: esquinas grandes, asa superior, filas con
 * icono en baldosa y efecto ripple. Se construye en código, sin librerías extra.
 */
final class SheetDialog {

    final Dialog dialog;
    final LinearLayout body;

    SheetDialog(Activity activity, String title) {
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(sheetBackground(activity));
        root.setPadding(dp(activity, 22), dp(activity, 14), dp(activity, 22), dp(activity, 28));

        View handle = new View(activity);
        handle.setBackground(roundRect(activity, R.color.outline, 2));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(activity, 36), dp(activity, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(activity, 16);
        root.addView(handle, hlp);

        TextView titleView = new TextView(activity);
        titleView.setText(title);
        titleView.setTextSize(20);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(ContextCompat.getColor(activity, R.color.text));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(dp(activity, 12), 0, 0, dp(activity, 8));
        root.addView(titleView, tlp);

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroupParams.MATCH, ViewGroupParams.WRAP);
            w.setGravity(Gravity.BOTTOM);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.45f);
        }
    }

    /** Añade un bloque (vista) al cuerpo de la hoja. */
    void add(View v) {
        if (v.getLayoutParams() == null) {
            v.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        body.addView(v);
    }

    /** Fila con icono; al pulsarla la hoja se cierra y se ejecuta la acción. */
    void addRow(int iconRes, String label, String subtitle, final Runnable action) {
        add(row(dialog.getContext(), iconRes, label, subtitle, new View.OnClickListener() {
            @Override public void onClick(View v) {
                dismiss();
                if (action != null) action.run();
            }
        }));
    }

    /** Botón "Cerrar" al pie de la hoja. */
    void addClose() {
        add(button(dialog.getContext(), "Cerrar", false, new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        }));
    }

    void show() {
        dialog.show();
        FontHelper.apply(dialog.getContext(), dialog.getWindow().getDecorView());
    }

    void dismiss() { dialog.dismiss(); }

    static View row(Context c, int iconRes, String label, String subtitle, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        r.setBackground(ripple(c, 20));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(l);
        r.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (iconRes != 0) {
            ImageView icon = new ImageView(c);
            icon.setImageResource(iconRes);
            icon.setBackground(MangaUi.cardBackground(c));
            icon.setPadding(dp(c, 9), dp(c, 9), dp(c, 9), dp(c, 9));
            r.addView(icon, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        }

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(iconRes != 0 ? dp(c, 14) : 0);
        r.addView(texts, tlp);

        TextView title = new TextView(c);
        title.setText(label);
        title.setTextSize(16);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(ContextCompat.getColor(c, R.color.text));
        texts.addView(title);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(c);
            sub.setText(subtitle);
            sub.setTextSize(12);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
            texts.addView(sub);
        }
        return r;
    }

    /** Botón de ancho completo: relleno (primario) o tonal (superficie). */
    static TextView button(Context c, String label, boolean filled, View.OnClickListener l) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(ContextCompat.getColor(c, filled ? R.color.on_primary : R.color.text));
        b.setBackground(MangaUi.buttonBackground(c, filled));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 52));
        lp.topMargin = dp(c, 12);
        b.setLayoutParams(lp);
        return b;
    }

    private static Drawable sheetBackground(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ContextCompat.getColor(c, R.color.surface));
        g.setStroke(dp(c, 2), ContextCompat.getColor(c, R.color.outline));
        float r = dp(c, 32);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    private static Drawable ripple(Context c, int radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(c, radiusDp));
        return new RippleDrawable(
                ColorStateList.valueOf(ContextCompat.getColor(c, R.color.surface_selected)), null, mask);
    }

    private static GradientDrawable roundRect(Context c, int colorRes, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ContextCompat.getColor(c, colorRes));
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static final class ViewGroupParams {
        static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
        static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    }
}
