package com.orion.myapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Página de inicio minimalista:
 * fondo personalizable, emblema circular centrado y píldora de búsqueda.
 * Sin reloj ni favoritos en la home (van a ajustes / menú).
 */
public final class StartView extends FrameLayout {

    public interface Listener {
        void onOpenUrl(String url);
        void onSearch(String query);
    }

    private final ImageView background;
    private final ImageView emblemImage;
    private final View emblemIcon;
    private final EditText search;
    private final SharedPreferences prefs;
    private Listener listener;
    private View scrimRef;

    public StartView(Context context, SharedPreferences prefs) {
        super(context);
        this.prefs = prefs;

        // Fondo a pantalla completa
        background = new ImageView(context);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        background.setVisibility(View.GONE);
        addView(background, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Velo solo cuando hay foto de fondo
        final View scrim = new View(context);
        scrim.setBackgroundColor(0x33000000);
        scrim.setVisibility(View.GONE);
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Contenido centrado verticalmente
        LinearLayout center = new LinearLayout(context);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        center.setPadding(dp(24), dp(16), dp(24), dp(72));
        LayoutParams centerLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        centerLp.gravity = Gravity.CENTER;
        addView(center, centerLp);

        // Emblema circular (imagen de fondo o icono explore)
        FrameLayout emblem = new FrameLayout(context);
        int emblemSize = dp(80);
        // Emblema en panel manga: marco de tinta con sombra dura; la imagen queda dentro del marco
        emblem.setBackground(MangaUi.cardBackground(context));
        emblem.setPadding(dp(3), dp(3), dp(6), dp(6));

        emblemImage = new ImageView(context);
        emblemImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        emblemImage.setVisibility(View.GONE);
        emblem.addView(emblemImage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_search);
        icon.setColorFilter(resolveColor(R.color.text, 0xFFE5E2E1));
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(32), dp(32));
        iconLp.gravity = Gravity.CENTER;
        emblem.addView(icon, iconLp);
        emblemIcon = icon;

        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(emblemSize, emblemSize);
        emblemLp.bottomMargin = dp(24);
        center.addView(emblem, emblemLp);

        // Píldora de búsqueda
        LinearLayout searchRow = new LinearLayout(context);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(16), 0, dp(16), 0);
        searchRow.setMinimumHeight(dp(48));
        searchRow.setBackground(MangaUi.cardBackground(context));

        search = new EditText(context);
        search.setHint("Buscar o escribir dirección");
        search.setHintTextColor(resolveColor(R.color.text_secondary, 0xFF909095));
        search.setTextColor(resolveColor(R.color.text, 0xFFE5E2E1));
        search.setTextSize(15);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        search.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || enter) {
                submitSearch();
                return true;
            }
            return false;
        });
        searchRow.addView(search);

        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        shortcutBox = new LinearLayout(getContext());
        shortcutBox.setOrientation(LinearLayout.VERTICAL);
        shortcutBox.setGravity(Gravity.CENTER_HORIZONTAL);
        shortcutBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams shortcutLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        shortcutLp.bottomMargin = dp(20);
        center.addView(shortcutBox, shortcutLp);
        center.addView(searchRow, searchLp);

        this.scrimRef = scrim;
        this.contentBox = center;
        this.pillRow = searchRow;
    }

    // Contenido de inicio y píldora de búsqueda, para levantarlos sobre el teclado.
    private LinearLayout contentBox;
    private LinearLayout pillRow;
    private int keyboardInset;

    /** Altura del teclado en píxeles (0 si está cerrado). Sube la píldora para que no quede tapada. */
    public void setKeyboardInset(int imePx) {
        keyboardInset = Math.max(0, imePx);
        applyKeyboardLift();
    }

    private void applyKeyboardLift() {
        if (contentBox == null || pillRow == null) return;
        if (keyboardInset <= 0 || getHeight() <= 0) {
            contentBox.setTranslationY(0);
            return;
        }
        int keyboardTop = getHeight() - keyboardInset;
        int pillBottom = contentBox.getTop() + pillRow.getBottom();
        int target = keyboardTop - dp(24) - pillBottom;
        contentBox.setTranslationY(Math.min(0, target));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyKeyboardLift();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void clearSearch() {
        if (search != null) search.setText("");
    }

    public void focusSearch() {
        if (search != null) {
            search.requestFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(search, 0);
        }
    }

    private void submitSearch() {
        String q = search.getText().toString().trim();
        if (q.isEmpty() || listener == null) return;
        listener.onSearch(q);
    }

    /** Compat: reloj ya no se usa en esta home. */
    public void startTicking() {}
    public void stopTicking() {}

    /** Compat: favoritos no se muestran en esta home. */
    public void setFavorites(org.json.JSONArray arr) {}

    public void setBackgroundBitmap(Bitmap bmp) {
        if (bmp == null) {
            background.setImageDrawable(null);
            background.setVisibility(View.GONE);
            if (scrimRef != null) scrimRef.setVisibility(View.GONE);
            emblemImage.setImageDrawable(null);
            emblemImage.setVisibility(View.GONE);
            emblemIcon.setVisibility(View.VISIBLE);
            return;
        }
        background.setImageBitmap(bmp);
        background.setVisibility(View.VISIBLE);
        if (scrimRef != null) scrimRef.setVisibility(View.VISIBLE);
        // Emblema muestra un recorte del fondo
        emblemImage.setImageDrawable(new BitmapDrawable(getResources(), bmp));
        emblemImage.setVisibility(View.VISIBLE);
        emblemIcon.setVisibility(View.GONE);
    }

    // Accesos directos: cuadros con la inicial del sitio, uno por favorito.
    private final LinearLayout shortcutBox;
    private OnShortcutClick shortcutClick;

    public interface OnShortcutClick {
        void open(String url);
    }

    public void setOnShortcutClick(OnShortcutClick l) {
        shortcutClick = l;
    }

    public void setShortcuts(java.util.List<String[]> items) {
        shortcutBox.removeAllViews();
        if (items == null || items.isEmpty()) {
            shortcutBox.setVisibility(View.GONE);
            return;
        }
        shortcutBox.setVisibility(View.VISIBLE);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                shortcutBox.addView(row);
            }
            row.addView(shortcutTile(items.get(i)[0], items.get(i)[1]));
        }
    }

    private View shortcutTile(final String title, final String url) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(4), dp(4), dp(4), dp(4));

        String host = null;
        try { host = android.net.Uri.parse(url).getHost(); } catch (Exception ignored) {}
        String src = (host != null && !host.isEmpty()) ? host : title;
        src = src.replaceFirst("^www\\.", "").trim();
        String letter = src.isEmpty() ? "?" : src.substring(0, 1).toUpperCase(java.util.Locale.ROOT);

        TextView box = new TextView(getContext());
        box.setText(letter);
        box.setTextSize(20);
        box.setTypeface(null, android.graphics.Typeface.BOLD);
        box.setTextColor(resolveColor(R.color.text, 0xFF1A1512));
        box.setGravity(Gravity.CENTER);
        box.setBackground(MangaUi.cardBackground(getContext()));
        tile.addView(box, new LinearLayout.LayoutParams(dp(56), dp(56)));

        TextView label = new TextView(getContext());
        label.setText(title);
        label.setTextSize(11);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setTextColor(resolveColor(R.color.text, 0xFF1A1512));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        tile.addView(label, lp);

        tile.setClickable(true);
        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (shortcutClick != null) shortcutClick.open(url);
            }
        });
        return tile;
    }

    private int resolveColor(int resId, int fallback) {
        try {
            return getResources().getColor(resId);
        } catch (Exception e) {
            return fallback;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
