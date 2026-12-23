package com.orion.myapp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * Capa sobre el video a pantalla completa. Un deslizamiento vertical ajusta:
 * mitad izquierda = brillo, mitad derecha = volumen. El indicador solo aparece
 * mientras se desliza. Los toques normales (play, pausa...) pasan al reproductor.
 */
final class FullscreenGestureLayer extends FrameLayout {

    interface Controller {
        float brightness();          // 0..1
        void setBrightness(float v); // 0..1
        float volume();              // 0..1
        void setVolume(float v);     // 0..1
    }

    private final Controller ctl;
    private final int slop;
    private final LinearLayout hud;
    private final TextView hudText;
    private final ProgressBar hudBar;

    private float downX;
    private float downY;
    private float startValue;
    private boolean leftSide;
    private boolean adjusting;
    private boolean hudScheduledHide;

    private final Runnable hideHud = new Runnable() {
        @Override public void run() {
            hud.animate().alpha(0f).setDuration(250).withEndAction(new Runnable() {
                @Override public void run() {
                    if (!adjusting) hud.setVisibility(GONE);
                }
            });
        }
    };

    FullscreenGestureLayer(Context c, Controller controller, int accent) {
        super(c);
        this.ctl = controller;
        this.slop = ViewConfiguration.get(c).getScaledTouchSlop();

        hud = new LinearLayout(c);
        hud.setOrientation(LinearLayout.VERTICAL);
        hud.setGravity(Gravity.CENTER_HORIZONTAL);
        hud.setPadding(dp(18), dp(12), dp(18), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3000000);
        bg.setCornerRadius(dp(10));
        hud.setBackground(bg);

        hudText = new TextView(c);
        hudText.setTextColor(0xFFFFFFFF);
        hudText.setTextSize(16);
        hudText.setTypeface(null, android.graphics.Typeface.BOLD);
        hud.addView(hudText);

        hudBar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        hudBar.setMax(100);
        hudBar.setProgressTintList(ColorStateList.valueOf(accent));
        hudBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(180), dp(6));
        barLp.topMargin = dp(8);
        hud.addView(hudBar, barLp);

        hud.setVisibility(GONE);
        addView(hud, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                adjusting = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (adjusting) return true;
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                // Solo gestos claramente verticales; un toque o un deslizamiento horizontal pasa al video.
                if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                    startGesture();
                    return true;
                }
                return false;
            }
            default:
                return adjusting;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!adjusting) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float height = Math.max(1, getHeight());
                float fraction = (downY - e.getY()) / height; // arriba = positivo
                applyValue(clamp(startValue + fraction));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                adjusting = false;
                scheduleHide();
                return true;
            default:
                return true;
        }
    }

    private void startGesture() {
        adjusting = true;
        leftSide = downX < getWidth() / 2f;
        startValue = leftSide ? ctl.brightness() : ctl.volume();
        removeCallbacks(hideHud);
        hud.animate().cancel();
        hud.setAlpha(1f);
        hud.setVisibility(VISIBLE);
        applyValue(startValue);
    }

    private void applyValue(float v) {
        int pct = Math.round(v * 100);
        if (leftSide) {
            ctl.setBrightness(Math.max(0.02f, v));
            hudText.setText("Brillo " + pct + "%");
        } else {
            ctl.setVolume(v);
            hudText.setText("Volumen " + pct + "%");
        }
        hudBar.setProgress(pct);
    }

    private void scheduleHide() {
        removeCallbacks(hideHud);
        postDelayed(hideHud, 500);
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
