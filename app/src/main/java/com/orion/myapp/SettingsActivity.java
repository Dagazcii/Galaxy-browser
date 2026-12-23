package com.orion.myapp;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ajustes estilo minimalista (diseño hub + categorías).
 * Categorías: General, Personalización, Privacidad, Avanzado, Scripts, Información.
 */
public class SettingsActivity extends Activity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    private SharedPreferences prefs;
    private AdBlockManager adBlock;

    private FrameLayout contentHost;
    private View hubView;
    private String currentSection = "hub";

    private int bg;
    private int surface;
    private int surfaceLow;
    private int surfaceHigh;
    private int onSurface;
    private int onSurfaceVariant;
    private int outline;

    private static final class Category {
        final String id;
        final String title;
        final String subtitle;
        Category(String id, String title, String subtitle) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private final List<Category> categories = new ArrayList<>();
    private final List<View> categoryRows = new ArrayList<>();
    private TextView emptyHint;

    @Override
    protected void onResume() {
        super.onResume();
        FontHelper.apply(this, getWindow().getDecorView());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Accent.apply(this);

        prefs = getSharedPreferences(BackgroundManager.PREFS, MODE_PRIVATE);
        adBlock = new AdBlockManager(this);

        bg = color(R.color.background);
        surface = color(R.color.surface);
        surfaceLow = color(R.color.surface_variant);
        surfaceHigh = color(R.color.surface_selected);
        onSurface = color(R.color.text);
        onSurfaceVariant = color(R.color.text_secondary);
        outline = color(R.color.outline);

        categories.clear();
        categories.add(new Category("general", "General", "Inicio, pestañas y navegación"));
        categories.add(new Category("personalizacion", "Personalización", "Fondo, reloj, tema y buscador"));
        categories.add(new Category("privacidad", "Privacidad", "Anuncios, cookies y datos"));
        categories.add(new Category("avanzado", "Avanzado", "Sitio de escritorio y permisos"));
        categories.add(new Category("scripts", "Scripts", "Suscripciones de filtros y listas"));
        categories.add(new Category("informacion", "Información", "Acerca de Orion"));

        contentHost = new FrameLayout(this);
        contentHost.setBackgroundColor(bg);
        setContentView(contentHost);

        showHub();
    }

    @Override
    public void onBackPressed() {
        if (!"hub".equals(currentSection)) {
            showHub();
            return;
        }
        super.onBackPressed();
    }

    // ---------- Hub (diseño del mockup) ----------

    private void showHub() {
        currentSection = "hub";
        categoryRows.clear();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        // Top app bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(10), dp(16), dp(6));
        header.setMinimumHeight(dp(56));

        ImageButton back = iconButton(android.R.drawable.ic_menu_revert);
        // Prefer vector if available
        try {
            back.setImageResource(R.drawable.ic_back);
            back.setColorFilter(onSurface);
        } catch (Exception ignored) {}
        back.setContentDescription("Volver");
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = new TextView(this);
        title.setText("Ajustes");
        title.setTextSize(18);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(onSurface);
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title);
        root.addView(header);

        // Body
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(32));
        scroll.addView(body);

        // Search
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(16), 0, dp(16), 0);
        searchRow.setMinimumHeight(dp(44));
        searchRow.setBackground(MangaUi.cardBackground(this));

        EditText search = new EditText(this);
        search.setHint("Buscar");
        search.setHintTextColor(onSurfaceVariant);
        search.setTextColor(onSurface);
        search.setTextSize(15);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        searchRow.addView(search);
        body.addView(searchRow, lp(0, 0, 0, 12));

        // List
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(4), 0, 0);

        for (Category c : categories) {
            View row = categoryRow(c);
            categoryRows.add(row);
            list.addView(row);
        }
        body.addView(list);

        emptyHint = new TextView(this);
        emptyHint.setText("No se encontraron ajustes.");
        emptyHint.setTextColor(onSurfaceVariant);
        emptyHint.setTextSize(15);
        emptyHint.setPadding(dp(4), dp(16), dp(4), dp(16));
        emptyHint.setVisibility(View.GONE);
        body.addView(emptyHint);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                filterCategories(s == null ? "" : s.toString());
            }
        });

        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        hubView = root;
        contentHost.removeAllViews();
        contentHost.addView(hubView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void filterCategories(String raw) {
        String q = normalize(raw.trim());
        int visible = 0;
        for (int i = 0; i < categories.size(); i++) {
            Category c = categories.get(i);
            boolean match = q.isEmpty()
                    || normalize(c.title).contains(q)
                    || normalize(c.subtitle).contains(q)
                    || normalize(c.id).contains(q);
            categoryRows.get(i).setVisibility(match ? View.VISIBLE : View.GONE);
            if (match) visible++;
        }
        if (emptyHint != null) {
            emptyHint.setVisibility(visible == 0 ? View.VISIBLE : View.GONE);
        }
    }

    private static String normalize(String str) {
        if (str == null) return "";
        String s = str.toLowerCase(Locale.ROOT);
        try {
            s = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                    .replaceAll("\\p{M}+", "");
        } catch (Exception ignored) {}
        return s;
    }

    private View categoryRow(final Category c) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(4), dp(12), dp(4), dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        applyRipple(row);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(c.title);
        t.setTextSize(16);
        t.setTextColor(onSurface);
        texts.addView(t);

        TextView s = new TextView(this);
        s.setText(c.subtitle);
        s.setTextSize(13);
        s.setTextColor(onSurfaceVariant);
        s.setPadding(0, dp(2), 0, 0);
        texts.addView(s);
        row.addView(texts);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(22);
        chevron.setTextColor(onSurfaceVariant);
        chevron.setPadding(dp(8), 0, dp(4), 0);
        row.addView(chevron);

        row.setOnClickListener(v -> openSection(c.id));
        return row;
    }

    private void openSection(String id) {
        switch (id) {
            case "personalizacion":
                startActivity(new Intent(this, PersonalizationActivity.class));
                return;
            case "scripts":
                startActivity(new Intent(this, AdBlockActivity.class));
                return;
            case "general":
                showDetail("General", buildGeneral());
                break;
            case "privacidad":
                showDetail("Privacidad", buildPrivacy());
                break;
            case "avanzado":
                showDetail("Avanzado", buildAdvanced());
                break;
            case "informacion":
                showDetail("Información", buildInfo());
                break;
            default:
                break;
        }
    }

    // ---------- Detalle genérico ----------

    private void showDetail(String titleText, View content) {
        currentSection = titleText.toLowerCase(Locale.ROOT);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(10), dp(16), dp(6));
        header.setMinimumHeight(dp(56));

        ImageButton back = iconButton(R.drawable.ic_back);
        back.setColorFilter(onSurface);
        back.setContentDescription("Volver");
        back.setOnClickListener(v -> showHub());
        header.addView(back);

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(18);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(onSurface);
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(32));
        body.addView(content);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        contentHost.removeAllViews();
        contentHost.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
    }

    // ---------- Secciones ----------

    private View buildGeneral() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(sectionLabel("Navegación"));
        LinearLayout card = newCard();
        card.addView(prefSwitch("Confirmar al cerrar todas las pestañas", "confirm_close_all", true));
        card.addView(divider());
        card.addView(prefSwitch("Abrir enlaces externos en Orion", "open_external_in_app", true));
        col.addView(card);

        col.addView(sectionLabel("Descargas"));
        LinearLayout card2 = newCard();
        card2.addView(prefSwitch("Confirmar antes de descargar", "confirm_download", true));
        col.addView(card2);

        return col;
    }

    private View buildPrivacy() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // Anuncios
        col.addView(sectionLabel("Bloqueo de anuncios"));
        LinearLayout adCard = newCard();
        Switch adSwitch = makeSwitch("Bloquear anuncios");
        adSwitch.setChecked(adBlock.isEnabled());
        adSwitch.setOnCheckedChangeListener((b, on) -> {
            adBlock.setEnabled(on);
            Toast.makeText(this, on ? "Bloqueador activado" : "Bloqueador desactivado", Toast.LENGTH_SHORT).show();
        });
        adCard.addView(adSwitch);
        adCard.addView(divider());
        adCard.addView(actionRow("Suscripciones de filtros", "EasyList, español, privacidad…", v -> {
            startActivity(new Intent(this, AdBlockActivity.class));
        }));
        col.addView(adCard);

        // Cookies
        col.addView(sectionLabel("Cookies y seguimiento"));
        LinearLayout cookieCard = newCard();
        Switch cookieSwitch = makeSwitch("Bloquear todas las cookies");
        cookieSwitch.setChecked(prefs.getBoolean("block_cookies", false));
        cookieSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("block_cookies", on).apply();
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.setAcceptCookie(!on);
            if (on) {
                cm.removeAllCookies(null);
                cm.flush();
            }
            Toast.makeText(this, on ? "Cookies bloqueadas" : "Cookies permitidas", Toast.LENGTH_SHORT).show();
        });
        cookieCard.addView(cookieSwitch);
        cookieCard.addView(divider());

        Switch redirSwitch = makeSwitch("Bloquear redirecciones externas");
        redirSwitch.setChecked(prefs.getBoolean("block_redirects", false));
        redirSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("block_redirects", on).apply();
            Toast.makeText(this, on ? "Redirecciones bloqueadas" : "Redirecciones permitidas", Toast.LENGTH_SHORT).show();
        });
        cookieCard.addView(redirSwitch);
        TextView note = hint("Evita que una página te envíe a otro dominio sin avisar.");
        cookieCard.addView(note);
        col.addView(cookieCard);

        // Datos
        col.addView(sectionLabel("Datos"));
        LinearLayout dataCard = newCard();
        dataCard.addView(actionRow("Borrar datos de navegación", "Historial, cookies y caché", v -> {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Borrar datos")
                    .setMessage("Se borrarán historial, cookies y caché del WebView. Los favoritos y el fondo se conservan.")
                    .setPositiveButton("Borrar", (d, w) -> {
                        new HistoryManager(this).clear();
                        android.webkit.CookieManager.getInstance().removeAllCookies(null);
                        android.webkit.CookieManager.getInstance().flush();
                        android.webkit.WebStorage.getInstance().deleteAllData();
                        try {
                            deleteDir(getCacheDir());
                            deleteDir(new File(getApplicationInfo().dataDir, "app_webview"));
                        } catch (Exception ignored) {}
                        Toast.makeText(this, "Datos borrados", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
        }));
        dataCard.addView(divider());
        dataCard.addView(actionRow("Restablecer permisos por sitio", "Cámara, micrófono y ubicación", v -> {
            new SitePermissionsManager(this).clearAll();
            Toast.makeText(this, "Permisos restablecidos", Toast.LENGTH_SHORT).show();
        }));
        col.addView(dataCard);

        return col;
    }

    private View buildAdvanced() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(sectionLabel("Sitio web"));
        LinearLayout card = newCard();
        Switch desktop = makeSwitch("Sitio de escritorio por defecto");
        desktop.setChecked(prefs.getBoolean("desktop_site", false));
        desktop.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("desktop_site", on).apply();
            Toast.makeText(this,
                    on ? "Modo escritorio: se aplicará al volver al navegador"
                       : "Modo móvil: se aplicará al volver al navegador",
                    Toast.LENGTH_SHORT).show();
        });
        card.addView(desktop);
        card.addView(hint("Cambia el User-Agent y el viewport. También desde el menú ⋮ del navegador."));
        col.addView(card);

        col.addView(sectionLabel("Seguridad"));
        LinearLayout sec = newCard();
        sec.addView(actionRow("Restablecer permisos por sitio", "Cámara, micrófono, ubicación", v -> {
            new SitePermissionsManager(this).clearAll();
            Toast.makeText(this, "Permisos restablecidos", Toast.LENGTH_SHORT).show();
        }));
        col.addView(sec);

        return col;
    }

    private View buildInfo() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(sectionLabel("Acerca de"));
        LinearLayout card = newCard();
        card.addView(infoLine("Aplicación", "Orion"));
        card.addView(divider());
        card.addView(infoLine("Versión", "1.3"));
        card.addView(divider());
        card.addView(infoLine("Motor", "Android WebView"));
        card.addView(divider());
        card.addView(infoLine("Estilo", "Minimalista blanco y negro"));
        col.addView(card);

        TextView foot = new TextView(this);
        foot.setText("Navegador privado con bloqueo de anuncios, favoritos e inicio personalizable.");
        foot.setTextSize(13);
        foot.setTextColor(onSurfaceVariant);
        foot.setPadding(dp(4), dp(16), dp(4), 0);
        col.addView(foot);
        return col;
    }

    // ---------- UI helpers ----------

    private LinearLayout newCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(6), dp(14), dp(6));
        card.setBackground(MangaUi.cardBackground(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView sectionLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setAllCaps(true);
        label.setLetterSpacing(0.08f);
        label.setTextColor(onSurfaceVariant);
        label.setPadding(dp(4), dp(16), 0, dp(8));
        return label;
    }

    private Switch makeSwitch(String label) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(15);
        s.setTextColor(onSurface);
        s.setPadding(dp(2), dp(12), dp(2), dp(12));
        try {
            s.setTrackDrawable(MangaUi.switchTrack(this));
            s.setThumbDrawable(getResources().getDrawable(R.drawable.switch_thumb, null));
        } catch (Exception ignored) {}
        return s;
    }

    private Switch prefSwitch(String label, String key, boolean def) {
        Switch s = makeSwitch(label);
        s.setChecked(prefs.getBoolean(key, def));
        s.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(key, on).apply());
        return s;
    }

    private View actionRow(String title, String subtitle, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2), dp(12), dp(2), dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        applyRipple(row);
        row.setOnClickListener(click);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTextColor(onSurface);
        row.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12);
            s.setTextColor(onSurfaceVariant);
            s.setPadding(0, dp(2), 0, 0);
            row.addView(s);
        }
        return row;
    }

    private TextView hint(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(onSurfaceVariant);
        t.setPadding(dp(2), dp(4), dp(2), dp(8));
        return t;
    }

    private View infoLine(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(2), dp(12), dp(2), dp(12));
        TextView left = new TextView(this);
        left.setText(k);
        left.setTextSize(15);
        left.setTextColor(onSurface);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView right = new TextView(this);
        right.setText(v);
        right.setTextSize(15);
        right.setTextColor(onSurfaceVariant);
        row.addView(left);
        row.addView(right);
        return row;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(outline);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        v.setLayoutParams(lp);
        return v;
    }

    private ImageButton iconButton(int resId) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(resId);
        b.setBackground(null);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        b.setLayoutParams(lp);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        applyRipple(b);
        return b;
    }

    private void applyRipple(View v) {
        try {
            android.content.res.ColorStateList csl =
                    android.content.res.ColorStateList.valueOf(surfaceHigh);
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadius(dp(8));
            v.setBackground(new RippleDrawable(csl, null, mask));
        } catch (Exception e) {
            v.setBackgroundColor(0x00000000);
        }
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private int color(int res) {
        return getResources().getColor(res);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static void deleteDir(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteDir(f);
                else f.delete();
            }
        }
    }
}
