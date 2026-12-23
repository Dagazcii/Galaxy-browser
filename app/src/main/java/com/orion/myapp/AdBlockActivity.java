package com.orion.myapp;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Suscripciones de filtros — UI alineada al diseño minimalista (hub + lista + actualizar).
 */
public class AdBlockActivity extends Activity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    private AdBlockManager adBlock;
    private LinearLayout listContainer;
    private LinearLayout addPanel;
    private EditText newUrlInput;
    private TextView intervalValue;
    private TextView updatingHint;

    private int bg;
    private int surface;
    private int surfaceLow;
    private int surfaceHigh;
    private int onSurface;
    private int onVariant;
    private int outline;
    private int accent;

    @Override
    protected void onResume() {
        super.onResume();
        FontHelper.apply(this, getWindow().getDecorView());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Accent.apply(this);
        adBlock = new AdBlockManager(this);

        bg = color(R.color.background);
        surface = color(R.color.surface);
        surfaceLow = color(R.color.surface_variant);
        surfaceHigh = color(R.color.surface_selected);
        onSurface = color(R.color.text);
        onVariant = color(R.color.text_secondary);
        outline = color(R.color.outline);
        accent = Accent.color(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        setContentView(root);

        // ---- Header ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(8), dp(8), dp(8));
        header.setMinimumHeight(dp(56));
        GradientDrawable headerBorder = new GradientDrawable();
        headerBorder.setColor(bg);
        header.setBackground(headerBorder);

        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(onSurface);
        back.setBackground(null);
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        back.setLayoutParams(backLp);
        applyRipple(back);
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = new TextView(this);
        title.setText("Suscripciones de filtros");
        title.setTextSize(14);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(onSurface);
        title.setPadding(dp(4), 0, dp(8), 0);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        ImageButton addBtn = new ImageButton(this);
        addBtn.setImageResource(R.drawable.ic_plus);
        addBtn.setColorFilter(onSurface);
        addBtn.setBackground(null);
        addBtn.setContentDescription("Añadir suscripción");
        addBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        addBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        applyRipple(addBtn);
        addBtn.setOnClickListener(v -> toggleAddPanel());
        header.addView(addBtn);

        TextView updateBtn = new TextView(this);
        updateBtn.setText("ACTUALIZAR");
        updateBtn.setTextSize(14);
        updateBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        updateBtn.setTextColor(onSurface);
        updateBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        updateBtn.setAllCaps(true);
        applyRipple(updateBtn);
        updateBtn.setOnClickListener(v -> startUpdate());
        header.addView(updateBtn);

        root.addView(header);
        View headerLine = new View(this);
        headerLine.setBackgroundColor(outline);
        root.addView(headerLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        // ---- Add panel (hidden) ----
        addPanel = new LinearLayout(this);
        addPanel.setOrientation(LinearLayout.HORIZONTAL);
        addPanel.setGravity(Gravity.CENTER_VERTICAL);
        addPanel.setPadding(dp(16), dp(12), dp(16), dp(12));
        addPanel.setBackgroundColor(surfaceLow);
        addPanel.setVisibility(View.GONE);

        newUrlInput = new EditText(this);
        newUrlInput.setHint("https://...");
        newUrlInput.setHintTextColor(onVariant);
        newUrlInput.setTextColor(onSurface);
        newUrlInput.setTextSize(15);
        newUrlInput.setSingleLine(true);
        newUrlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        newUrlInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        newUrlInput.setBackground(null);
        newUrlInput.setBackground(MangaUi.cardBackground(this));
        newUrlInput.setPadding(dp(16), dp(10), dp(16), dp(10));
        newUrlInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addPanel.addView(newUrlInput);

        TextView addConfirm = new TextView(this);
        addConfirm.setText("Añadir");
        addConfirm.setTextSize(14);
        addConfirm.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        addConfirm.setTextColor(0xFFFFFFFF);
        addConfirm.setPadding(dp(16), dp(10), dp(16), dp(10));
        addConfirm.setBackground(MangaUi.buttonBackground(this, true));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        addLp.leftMargin = dp(8);
        addConfirm.setLayoutParams(addLp);
        addConfirm.setOnClickListener(v -> addCustomSubscription());
        addPanel.addView(addConfirm);
        root.addView(addPanel);
        View addLine = new View(this);
        addLine.setBackgroundColor(outline);
        root.addView(addLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(32));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Intervalo
        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.VERTICAL);
        intervalRow.setPadding(dp(16), dp(16), dp(16), dp(16));
        applyRipple(intervalRow);
        intervalRow.setClickable(true);
        TextView intervalTitle = new TextView(this);
        intervalTitle.setText("Intervalo de actualización");
        intervalTitle.setTextSize(16);
        intervalTitle.setTextColor(onSurface);
        intervalRow.addView(intervalTitle);
        intervalValue = new TextView(this);
        intervalValue.setTextSize(15);
        intervalValue.setTextColor(onVariant);
        intervalValue.setPadding(0, dp(4), 0, 0);
        intervalRow.addView(intervalValue);
        intervalRow.setOnClickListener(v -> cycleInterval());
        body.addView(intervalRow);

        // Section title
        TextView section = new TextView(this);
        section.setText("Suscripciones de filtros");
        section.setTextSize(14);
        section.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        section.setTextColor(accent);
        section.setPadding(dp(16), dp(16), dp(16), dp(8));
        body.addView(section);

        // Global enable as first subtle row
        body.addView(buildMasterToggle());

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(listContainer);

        updatingHint = new TextView(this);
        updatingHint.setTextSize(13);
        updatingHint.setTextColor(onVariant);
        updatingHint.setPadding(dp(16), dp(12), dp(16), dp(8));
        updatingHint.setVisibility(View.GONE);
        body.addView(updatingHint);

        refreshIntervalLabel();
        rebuildList();
    }

    private TextView masterSubtitle;
    private View masterDot;

    private View buildMasterToggle() {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(56));
        applyRipple(row);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(this);
        t.setText("Bloqueador activo");
        t.setTextSize(16);
        t.setTextColor(onSurface);
        texts.addView(t);
        masterSubtitle = new TextView(this);
        masterSubtitle.setText(adBlock.isEnabled()
                ? "Las listas habilitadas se aplican al navegar"
                : "Pulsa para activar el bloqueo");
        masterSubtitle.setTextSize(14);
        masterSubtitle.setTextColor(onVariant);
        masterSubtitle.setPadding(0, dp(2), 0, 0);
        texts.addView(masterSubtitle);
        row.addView(texts);

        masterDot = makeDot(adBlock.isEnabled());
        row.addView(masterDot);
        row.setOnClickListener(v -> {
            boolean next = !adBlock.isEnabled();
            adBlock.setEnabled(next);
            masterSubtitle.setText(next
                    ? "Las listas habilitadas se aplican al navegar"
                    : "Pulsa para activar el bloqueo");
            GradientDrawable g = (GradientDrawable) masterDot.getBackground();
            if (next) {
                g.setColor(accent);
                g.setStroke(0, 0);
            } else {
                g.setColor(0x00000000);
                g.setStroke(dp(2), outline);
            }
            Toast.makeText(this, next ? "Bloqueador activado" : "Bloqueador desactivado", Toast.LENGTH_SHORT).show();
        });
        return row;
    }

    private void rebuildList() {
        listContainer.removeAllViews();
        List<AdBlockManager.Subscription> subs = adBlock.getSubscriptions();
        long ts = adBlock.lastUpdated();
        String when = formatWhen(ts);
        for (final AdBlockManager.Subscription sub : subs) {
            listContainer.addView(buildFilterRow(sub, when));
        }
    }

    private View buildFilterRow(final AdBlockManager.Subscription sub, String when) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(64));
        applyRipple(row);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(this);
        name.setText(sub.displayName);
        name.setTextSize(16);
        name.setTextColor(onSurface);
        name.setMaxLines(2);
        texts.addView(name);

        TextView status = new TextView(this);
        int filters = sub.filterCount > 0 ? sub.filterCount : 0;
        String statusText = filters > 0
                ? (filters + " filtros, " + when)
                : when;
        status.setText(statusText);
        status.setTextSize(14);
        status.setTextColor(onVariant);
        status.setPadding(0, dp(2), 0, 0);
        status.setTag("status:" + sub.id);
        texts.addView(status);
        row.addView(texts);

        final View dot = makeDot(sub.enabled);
        row.addView(dot);

        row.setOnClickListener(v -> {
            boolean next = !adBlock.isSubscriptionEnabled(sub.id);
            adBlock.setSubscriptionEnabled(sub.id, next);
            // update dot
            GradientDrawable g = (GradientDrawable) dot.getBackground();
            if (next) {
                g.setColor(accent);
                g.setStroke(0, 0);
            } else {
                g.setColor(0x00000000);
                g.setStroke(dp(2), outline);
            }
            Toast.makeText(this,
                    next ? sub.displayName + " activada" : sub.displayName + " desactivada",
                    Toast.LENGTH_SHORT).show();
        });

        // long press to remove custom
        if (sub.custom) {
            row.setOnLongClickListener(v -> {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("Quitar suscripción")
                        .setMessage("¿Eliminar " + sub.displayName + "?")
                        .setPositiveButton("Eliminar", (d, w) -> {
                            adBlock.removeCustomSubscription(sub.url);
                            rebuildList();
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
                return true;
            });
        }
        return row;
    }

    private View makeDot(boolean on) {
        View dot = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.leftMargin = dp(12);
        dot.setLayoutParams(lp);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (on) {
            g.setColor(accent);
        } else {
            g.setColor(0x00000000);
            g.setStroke(dp(2), outline);
        }
        dot.setBackground(g);
        return dot;
    }

    private void toggleAddPanel() {
        boolean show = addPanel.getVisibility() != View.VISIBLE;
        addPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) newUrlInput.requestFocus();
    }

    private void addCustomSubscription() {
        String url = newUrlInput.getText().toString().trim();
        if (url.isEmpty()) {
            Toast.makeText(this, "Escribe una URL de lista", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        if (adBlock.addCustomSubscription(url)) {
            newUrlInput.setText("");
            addPanel.setVisibility(View.GONE);
            rebuildList();
            Toast.makeText(this, "Suscripción añadida. Pulsa ACTUALIZAR.", Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "No se pudo añadir (¿ya existe?)", Toast.LENGTH_SHORT).show();
        }
    }

    private void cycleInterval() {
        int hours = adBlock.getUpdateIntervalHours();
        int next;
        String label;
        if (hours <= 12) {
            next = 24;
            label = "Cada día";
        } else if (hours <= 24) {
            next = 72;
            label = "Cada 3 días";
        } else if (hours <= 72) {
            next = 168;
            label = "Cada semana";
        } else {
            next = 12;
            label = "Cada 12 horas";
        }
        adBlock.setUpdateIntervalHours(next);
        intervalValue.setText(label);
        Toast.makeText(this, "Intervalo: " + label, Toast.LENGTH_SHORT).show();
    }

    private void refreshIntervalLabel() {
        int hours = adBlock.getUpdateIntervalHours();
        String label;
        if (hours <= 12) label = "Cada 12 horas";
        else if (hours <= 24) label = "Cada día";
        else if (hours <= 72) label = "Cada 3 días";
        else label = "Cada semana";
        intervalValue.setText(label);
    }

    private void startUpdate() {
        if (adBlock.isUpdating()) {
            Toast.makeText(this, "Ya se están actualizando…", Toast.LENGTH_SHORT).show();
            return;
        }
        updatingHint.setVisibility(View.VISIBLE);
        updatingHint.setText("Descargando listas…");
        // Mark all statuses as updating
        for (int i = 0; i < listContainer.getChildCount(); i++) {
            View row = listContainer.getChildAt(i);
            markRowUpdating(row, true);
        }
        adBlock.updateListsAsync(new AdBlockManager.UpdateCallback() {
            @Override public void onDone(boolean ok, String message) {
                updatingHint.setText(ok ? message : ("Error: " + message));
                rebuildList();
                Toast.makeText(AdBlockActivity.this, message, Toast.LENGTH_LONG).show();
            }

            @Override public void onProgress(String message) {
                updatingHint.setText(message);
            }
        });
    }

    private void markRowUpdating(View row, boolean updating) {
        if (!(row instanceof LinearLayout)) return;
        LinearLayout ll = (LinearLayout) row;
        if (ll.getChildCount() < 1) return;
        View texts = ll.getChildAt(0);
        if (!(texts instanceof LinearLayout)) return;
        LinearLayout tll = (LinearLayout) texts;
        if (tll.getChildCount() < 2) return;
        TextView status = (TextView) tll.getChildAt(1);
        String cur = status.getText() == null ? "" : status.getText().toString();
        String count = cur.contains(",") ? cur.split(",")[0] : cur;
        status.setText(updating ? (count + ", actualizando…") : cur);
    }

    private String formatWhen(long ts) {
        if (ts <= 0) return "versión empaquetada";
        long ago = System.currentTimeMillis() - ts;
        if (ago < 60_000) return "actualizado ahora mismo";
        if (ago < 3_600_000) return "actualizado hace " + (ago / 60_000) + " min";
        if (ago < 86_400_000) return "actualizado hace " + (ago / 3_600_000) + " h";
        return "actualizado el " + new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(ts));
    }

    private void applyRipple(View v) {
        try {
            android.content.res.ColorStateList csl =
                    android.content.res.ColorStateList.valueOf(surfaceHigh);
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            v.setBackground(new RippleDrawable(csl, null, mask));
        } catch (Exception e) {
            v.setBackgroundColor(0x00000000);
        }
    }

    private int color(int res) {
        return getResources().getColor(res);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
