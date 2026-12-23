package com.orion.myapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla de biblioteca: Marcadores / Historial / Páginas guardadas.
 * Diseño basado en historial.html; muestra solo el historial real de la app.
 */
public class HistoryActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_ACTION = "action";
    public static final String ACTION_TABS = "tabs";

    private static final int TAB_BOOKMARKS = 0;
    private static final int TAB_HISTORY = 1;
    private static final int TAB_SAVED = 2;

    private static final class Entry {
        final String title;
        final String url;
        final long ts;

        Entry(String title, String url, long ts) {
            this.title = title;
            this.url = url;
            this.ts = ts;
        }
    }

    /** Colores del diseño de referencia: claro y oscuro. */
    private static final class Palette {
        int surface, surfaceLow, surfaceContainer, surfaceHigh, onSurface, onSurfaceVariant, outlineVariant;
    }

    private HistoryManager history;
    private Palette pal;
    private final List<Entry> entries = new ArrayList<>();
    private boolean editing;
    private int activeTab = TAB_HISTORY;

    private final TextView[] tabViews = new TextView[3];
    private final View[] panels = new View[3];
    private LinearLayout historyList;
    private TextView emptyMsg;
    private EditText search;
    private TextView editBtn;
    private LinearLayout footerActions;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();
        FontHelper.apply(this, getWindow().getDecorView());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Accent.apply(this);
        pal = buildPalette();
        history = new HistoryManager(this);
        loadEntries();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.surface);

        root.addView(buildHeader(), match(LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(divider(), match(dp(1)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(32));
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(body, bodyLp);

        body.addView(buildSearch(), match(LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout panelHost = new FrameLayout(this);
        LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        hostLp.topMargin = dp(16);
        body.addView(panelHost, hostLp);

        panels[TAB_HISTORY] = buildHistoryPanel();
        panels[TAB_BOOKMARKS] = buildEmptyPanel("No hay marcadores guardados todavía.");
        panels[TAB_SAVED] = buildEmptyPanel("No hay páginas guardadas sin conexión.");
        for (View p : panels) panelHost.addView(p, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(divider(), match(dp(1)));
        root.addView(buildFooter(), match(LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        selectTab(TAB_HISTORY);
        render();
    }

    // ---------- Datos ----------

    private void loadEntries() {
        entries.clear();
        JSONArray arr = history.load();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url", "");
            if (url.isEmpty()) continue;
            String title = o.optString("title", "");
            entries.add(new Entry(title.isEmpty() ? url : title, url, o.optLong("ts", 0)));
        }
    }

    // ---------- Construcción de la interfaz ----------

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(pal.surface);
        header.setPadding(dp(8), dp(8), dp(8), dp(4));
        header.setMinimumHeight(dp(56));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(pal.onSurface);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Volver");
        back.setBackground(selectableBackground());
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(tabs, tabsLp);

        String[] names = {"Marcadores", "Historial", "Páginas guardadas"};
        final int[] targets = {TAB_BOOKMARKS, TAB_HISTORY, TAB_SAVED};
        for (int i = 0; i < names.length; i++) {
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setTextSize(14);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(10), dp(4), dp(10));
            t.setBackground(selectableBackground());
            final int target = targets[i];
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(target); }
            });
            tabViews[targets[i]] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        return header;
    }

    private LinearLayout buildSearch() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(16), 0, dp(16), 0);
        box.setMinimumHeight(dp(44));
        box.setBackground(roundRect(pal.surfaceContainer, 999));

        search = new EditText(this);
        search.setHint("Buscar");
        search.setSingleLine(true);
        search.setBackgroundColor(0x00000000);
        search.setTextSize(15);
        search.setTextColor(pal.onSurface);
        search.setHintTextColor(pal.onSurfaceVariant);
        search.setPadding(0, 0, 0, 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { render(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        box.addView(search, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return box;
    }

    private ScrollView buildHistoryPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        historyList = col;
        sv.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        emptyMsg = new TextView(this);
        emptyMsg.setText("No hay elementos en el historial.");
        emptyMsg.setTextSize(15);
        emptyMsg.setTextColor(pal.onSurfaceVariant);
        emptyMsg.setGravity(Gravity.CENTER);
        emptyMsg.setPadding(0, dp(24), 0, dp(24));
        col.addView(emptyMsg, match(LinearLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private View buildEmptyPanel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(pal.onSurfaceVariant);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), dp(48), dp(16), dp(48));
        return tv;
    }

    private LinearLayout buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(pal.surface);
        footer.setPadding(dp(16), 0, dp(16), 0);
        footer.setMinimumHeight(dp(52));

        TextView tabs = actionText("Pestañas");
        tabs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_ACTION, ACTION_TABS));
                finish();
            }
        });
        footer.addView(tabs, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        footerActions = new LinearLayout(this);
        footerActions.setOrientation(LinearLayout.HORIZONTAL);
        footerActions.setGravity(Gravity.CENTER_VERTICAL);

        TextView clear = actionText("Eliminar todo");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmClearAll(); }
        });
        footerActions.addView(clear);

        editBtn = actionText("Editar");
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                editing = !editing;
                editBtn.setText(editing ? "Listo" : "Editar");
                render();
            }
        });
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        editLp.leftMargin = dp(16);
        footerActions.addView(editBtn, editLp);

        footer.addView(footerActions);
        return footer;
    }

    private TextView actionText(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(14);
        t.setTextColor(pal.onSurface);
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        t.setBackground(selectableBackground());
        return t;
    }

    // ---------- Lógica ----------

    private void selectTab(int tab) {
        activeTab = tab;
        for (int i = 0; i < tabViews.length; i++) {
            boolean active = i == tab;
            tabViews[i].setTextColor(active ? pal.onSurface : pal.onSurfaceVariant);
            tabViews[i].setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        }
        for (int i = 0; i < panels.length; i++) {
            panels[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
        }
        // Editar y Eliminar todo solo aplican al historial
        footerActions.setVisibility(tab == TAB_HISTORY ? View.VISIBLE : View.GONE);
        if (tab != TAB_HISTORY && editing) {
            editing = false;
            editBtn.setText("Editar");
            render();
        }
    }

    private void render() {
        if (historyList == null) return;
        // Quita las filas, pero conserva el mensaje vacío (último hijo)
        while (historyList.getChildCount() > 1) historyList.removeViewAt(0);

        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        long todayStart = startOfDay(now, 0);
        long yesterdayStart = startOfDay(now, -1);

        String lastGroup = null;
        int shown = 0;
        for (Entry e : entries) {
            if (!q.isEmpty()
                    && !e.title.toLowerCase(Locale.ROOT).contains(q)
                    && !e.url.toLowerCase(Locale.ROOT).contains(q)) continue;
            String group = groupOf(e.ts, todayStart, yesterdayStart);
            if (!group.equals(lastGroup)) {
                historyList.addView(groupLabel(group), historyList.getChildCount() - 1);
                lastGroup = group;
            }
            historyList.addView(buildRow(e), historyList.getChildCount() - 1);
            shown++;
        }
        emptyMsg.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }

    private View buildRow(final Entry e) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));

        TextView tile = new TextView(this);
        tile.setText(letterOf(e));
        tile.setTextSize(13);
        tile.setTypeface(null, Typeface.BOLD);
        tile.setTextColor(pal.onSurface);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(roundRect(pal.surfaceContainer, 4));
        LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        tileLp.rightMargin = dp(16);
        row.addView(tile, tileLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(e.title);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextColor(pal.onSurface);
        col.addView(title, match(LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView url = new TextView(this);
        url.setText(displayUrl(e.url));
        url.setTextSize(12);
        url.setMaxLines(2);
        url.setEllipsize(android.text.TextUtils.TruncateAt.END);
        url.setTextColor(pal.onSurfaceVariant);
        col.addView(url, match(LinearLayout.LayoutParams.WRAP_CONTENT));

        row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (editing) {
            TextView remove = new TextView(this);
            remove.setText("\u2715");
            remove.setTextSize(16);
            remove.setTextColor(pal.onSurfaceVariant);
            remove.setGravity(Gravity.CENTER);
            remove.setPadding(dp(12), dp(8), dp(4), dp(8));
            remove.setContentDescription("Quitar del historial");
            remove.setBackground(selectableBackground());
            remove.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { removeEntry(e); }
            });
            row.addView(remove);
        } else {
            row.setBackground(selectableBackground());
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEntry(e); }
            });
        }
        return row;
    }

    private TextView groupLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(pal.onSurfaceVariant);
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private void openEntry(Entry e) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_URL, e.url));
        finish();
    }

    private void removeEntry(Entry e) {
        entries.remove(e);
        history.remove(e.url);
        render();
    }

    private void confirmClearAll() {
        if (entries.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setMessage("¿Borrar todo el historial?")
                .setPositiveButton("Borrar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        history.clear();
                        entries.clear();
                        editing = false;
                        editBtn.setText("Editar");
                        render();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ---------- Utilidades ----------

    private String groupOf(long ts, long todayStart, long yesterdayStart) {
        if (ts >= todayStart) return "Hoy";
        if (ts >= yesterdayStart) return "Ayer";
        return new SimpleDateFormat("d 'de' MMMM yyyy", new Locale("es")).format(ts);
    }

    private static long startOfDay(long ms, int dayOffset) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, dayOffset);
        return c.getTimeInMillis();
    }

    private static String letterOf(Entry e) {
        String host = null;
        try { host = Uri.parse(e.url).getHost(); } catch (Exception ignored) {}
        String src = (host != null && !host.isEmpty()) ? host : e.title;
        src = src.replaceFirst("^www\\.", "").trim();
        return src.isEmpty() ? "?" : src.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private static String displayUrl(String url) {
        return url.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
    }

    private Palette buildPalette() {
        Palette p = new Palette();
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            p.surface = 0xFF000000; p.surfaceLow = 0xFF141414; p.surfaceContainer = 0xFF202124;
            p.surfaceHigh = 0xFF2A2A2D; p.onSurface = 0xFFE5E2E1; p.onSurfaceVariant = 0xFF909095;
            p.outlineVariant = 0xFF2F3033;
        } else {
            p.surface = 0xFFFCF8F8; p.surfaceLow = 0xFFF7F3F2; p.surfaceContainer = 0xFFF1EDED;
            p.surfaceHigh = 0xFFEBE7E7; p.onSurface = 0xFF1C1B1C; p.onSurfaceVariant = 0xFF46474A;
            p.outlineVariant = 0xFFC6C6CA;
        }
        return p;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(pal.outlineVariant);
        return v;
    }

    private GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private android.graphics.drawable.Drawable selectableBackground() {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return getDrawable(tv.resourceId);
    }

    private LinearLayout.LayoutParams match(int height) {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
