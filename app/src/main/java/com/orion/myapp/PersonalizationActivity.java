package com.orion.myapp;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Personalización: fondo, buscador y tema (paleta manga).
 */
public class PersonalizationActivity extends Activity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    private SharedPreferences prefs;
    private BackgroundManager bg;

    private static final String KEY_SEARCH_ENGINE = "search_engine";
    private static final String KEY_THEME = ThemeHelper.KEY_THEME;
    private static final int REQ_BG = BackgroundManager.REQ_BG;

    private int textColor;
    private int secondary;
    private int outline;
    private int surface;
    private int bgColor;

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
        bg = new BackgroundManager(this);

        textColor = getResources().getColor(R.color.text);
        secondary = getResources().getColor(R.color.text_secondary);
        outline = getResources().getColor(R.color.outline);
        surface = getResources().getColor(R.color.surface);
        bgColor = getResources().getColor(R.color.background);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgColor);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("Personalización");
        title.setTextSize(28);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(textColor);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Aspecto de la página de inicio y del navegador");
        sub.setTextSize(13);
        sub.setTextColor(secondary);
        sub.setPadding(0, dp(4), 0, dp(16));
        root.addView(sub);

        // Fondo
        root.addView(section("Fondo de inicio"));
        LinearLayout bgCard = newCard();
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pick = outlineButton("Elegir de la galería");
        pick.setOnClickListener(v -> pickBackground());
        Button remove = outlineButton("Quitar");
        remove.setOnClickListener(v -> {
            bg.removeBackground();
            Toast.makeText(this, "Fondo restaurado", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(pick, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(8), 0);
        btnRow.addView(new View(this), gap);
        btnRow.addView(remove, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bgCard.addView(btnRow);
        TextView bgHint = new TextView(this);
        bgHint.setText("La foto se usa de fondo y en el círculo central de inicio.");
        bgHint.setTextSize(12);
        bgHint.setTextColor(secondary);
        bgHint.setPadding(0, dp(8), 0, 0);
        bgCard.addView(bgHint);
        root.addView(bgCard);

        // Motor
        root.addView(section("Motor de búsqueda"));
        LinearLayout engineCard = newCard();
        final String[] engines = {
                "https://duckduckgo.com",
                "https://www.google.com/search",
                "https://www.bing.com/search",
                "https://search.brave.com/search",
        };
        final String[] engineNames = {"DuckDuckGo", "Google", "Bing", "Brave"};
        Spinner engineSpinner = new Spinner(this);
        String savedEngine = prefs.getString(KEY_SEARCH_ENGINE, engines[0]);
        int selected = 0;
        for (int i = 0; i < engines.length; i++) {
            if (engines[i].equals(savedEngine)) selected = i;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, engineNames);
        engineSpinner.setAdapter(adapter);
        engineSpinner.setSelection(selected);
        engineSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                prefs.edit().putString(KEY_SEARCH_ENGINE, engines[position]).apply();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        engineCard.addView(engineSpinner);
        root.addView(engineCard);

        // Tema
        root.addView(section("Tema"));
        LinearLayout themeCard = newCard();
        final String[] themes = {"Automático", "Claro", "Oscuro"};
        final String[] themeValues = {"auto", "light", "dark"};
        Spinner themeSpinner = new Spinner(this);
        String savedTheme = prefs.getString(KEY_THEME, "auto");
        int themeSelected = 0;
        for (int i = 0; i < themeValues.length; i++) {
            if (themeValues[i].equals(savedTheme)) themeSelected = i;
        }
        ArrayAdapter<String> themeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, themes);
        themeSpinner.setAdapter(themeAdapter);
        themeSpinner.setSelection(themeSelected);
        themeSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                String value = themeValues[position];
                if (value.equals(prefs.getString(KEY_THEME, "auto"))) return;
                prefs.edit().putString(KEY_THEME, value).apply();
                applyTheme(value);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        themeCard.addView(themeSpinner);
        TextView themeHint = new TextView(this);
        themeHint.setText("Claro y oscuro usan la paleta manga. Automático sigue el sistema.");
        themeHint.setTextSize(12);
        themeHint.setTextColor(secondary);
        themeHint.setPadding(0, dp(8), 0, 0);
        themeCard.addView(themeHint);
        root.addView(themeCard);

        // Fuente: el cambio se aplica en vivo a toda la pantalla
        root.addView(section("Fuente"));
        LinearLayout fontCard = newCard();
        final String savedFont = FontHelper.current(this);
        Spinner fontSpinner = new Spinner(this);
        ArrayAdapter<String> fontAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FontHelper.NAMES);
        fontSpinner.setAdapter(fontAdapter);
        fontSpinner.setSelection(FontHelper.indexOf(savedFont));
        fontSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                String key = FontHelper.KEYS[position];
                if (key.equals(FontHelper.current(PersonalizationActivity.this))) return;
                prefs.edit().putString(FontHelper.KEY_FONT, key).apply();
                FontHelper.apply(PersonalizationActivity.this, getWindow().getDecorView());
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        fontCard.addView(fontSpinner);
        TextView fontPreview = new TextView(this);
        fontPreview.setText("Así se verá el texto: Hola, Anthony 123");
        fontPreview.setTextSize(18);
        fontPreview.setTextColor(textColor);
        fontPreview.setPadding(0, dp(12), 0, 0);
        fontCard.addView(fontPreview);
        root.addView(fontCard);

        // Color de acento: recrea esta pantalla y el navegador lo aplica al volver
        root.addView(section("Color de acento"));
        LinearLayout accentCard = newCard();
        final String currentAccent = Accent.current(this);
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Accent.KEYS.length; i++) {
            final String key = Accent.KEYS[i];
            Button b = outlineButton(Accent.NAMES[i]);
            styleChoice(b, key.equals(currentAccent));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString(AppPrefs.ACCENT, key).apply();
                    recreate();
                }
            });
            accentRow.addView(b, choiceLp());
        }
        accentCard.addView(accentRow);
        root.addView(accentCard);

        // Barra de navegación arriba o abajo
        root.addView(section("Barra de navegación"));
        LinearLayout navCard = newCard();
        navCard.addView(segmented(new String[]{"Abajo", "Arriba"},
                prefs.getBoolean(AppPrefs.NAV_TOP, false) ? 1 : 0, new Pick() {
            @Override public void on(int index) {
                prefs.edit().putBoolean(AppPrefs.NAV_TOP, index == 1).apply();
            }
        }));
        root.addView(navCard);

        // Tamaño del texto de las páginas
        root.addView(section("Texto de las páginas"));
        LinearLayout zoomCard = newCard();
        final int zoomNow = AppPrefs.get(this).getInt(AppPrefs.TEXT_ZOOM, 100);
        final TextView zoomLabel = new TextView(this);
        zoomLabel.setText("Tamaño del texto: " + zoomNow + "%");
        zoomLabel.setTextSize(14);
        zoomLabel.setTextColor(textColor);
        zoomCard.addView(zoomLabel);
        android.widget.SeekBar zoomBar = new android.widget.SeekBar(this);
        zoomBar.setMax(12);
        zoomBar.setProgress(Math.max(0, Math.min(12, (zoomNow - 80) / 10)));
        zoomBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int progress, boolean fromUser) {
                zoomLabel.setText("Tamaño del texto: " + (80 + progress * 10) + "%");
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {
                prefs.edit().putInt(AppPrefs.TEXT_ZOOM, 80 + sb.getProgress() * 10).apply();
            }
        });
        zoomCard.addView(zoomBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(zoomCard);

        // Atajos de búsqueda
        root.addView(section("Atajos de búsqueda"));
        LinearLayout bangCard = newCard();
        bangCard.addView(toggle(AppPrefs.BANG, true, "Atajos activados", "Atajos desactivados"));
        TextView bangHint = new TextView(this);
        bangHint.setText("Escribe !yt, !wiki, !img, !g, !ddg o !maps seguido de tu búsqueda. Ejemplo: !yt gatos");
        bangHint.setTextSize(12);
        bangHint.setTextColor(secondary);
        bangHint.setPadding(dp(4), dp(8), dp(4), 0);
        bangCard.addView(bangHint);
        root.addView(bangCard);

        // Inicio y navegación
        root.addView(section("Inicio y navegación"));
        LinearLayout homeCard = newCard();
        homeCard.addView(toggle(AppPrefs.HOME_SHORTCUTS, true,
                "Accesos directos: visibles", "Accesos directos: ocultos"));
        homeCard.addView(toggle(AppPrefs.HIDE_ON_SCROLL, false,
                "Ocultar barras al bajar: sí", "Ocultar barras al bajar: no"));
        root.addView(homeCard);

        // Columnas del panel de pestañas
        root.addView(section("Columnas de pestañas"));
        LinearLayout colCard = newCard();
        int colNow = AppPrefs.get(this).getInt(AppPrefs.TAB_COLUMNS, 2);
        colCard.addView(segmented(new String[]{"2 columnas", "3 columnas"}, colNow >= 3 ? 1 : 0, new Pick() {
            @Override public void on(int index) {
                prefs.edit().putInt(AppPrefs.TAB_COLUMNS, index == 1 ? 3 : 2).apply();
            }
        }));
        root.addView(colCard);

        Button close = outlineButton("Cerrar");
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dp(28);
        close.setOnClickListener(v -> finish());
        root.addView(close, closeLp);
    }

    // ---------- Controles de personalización ----------

    private interface Pick {
        void on(int index);
    }

    private void styleChoice(Button b, boolean selected) {
        b.setBackground(MangaUi.buttonBackground(this, selected));
        b.setTextColor(selected ? getResources().getColor(R.color.on_primary) : textColor);
    }

    private LinearLayout.LayoutParams choiceLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        return lp;
    }

    // Botones en fila: uno activo a la vez.
    private LinearLayout segmented(String[] labels, int selected, final Pick pick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] buttons = new Button[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = outlineButton(labels[i]);
            buttons[i] = b;
            styleChoice(b, i == selected);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int k = 0; k < buttons.length; k++) styleChoice(buttons[k], k == idx);
                    pick.on(idx);
                }
            });
            row.addView(b, choiceLp());
        }
        return row;
    }

    // Botón de encendido/apagado que guarda su valor al tocarlo.
    private Button toggle(final String key, boolean defaultValue, final String onText, final String offText) {
        final boolean[] on = {prefs.getBoolean(key, defaultValue)};
        final Button b = outlineButton(on[0] ? onText : offText);
        styleChoice(b, on[0]);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                on[0] = !on[0];
                prefs.edit().putBoolean(key, on[0]).apply();
                b.setText(on[0] ? onText : offText);
                styleChoice(b, on[0]);
            }
        });
        return b;
    }

    private LinearLayout newCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(17), dp(13));
        card.setBackgroundResource(R.drawable.bg_manga_card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView section(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setAllCaps(true);
        label.setLetterSpacing(0.08f);
        label.setTextColor(Accent.color(this));
        label.setPadding(dp(4), dp(16), 0, dp(8));
        return label;
    }

    private Button outlineButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(textColor);
        b.setPadding(dp(12), dp(12), dp(15), dp(15));
        b.setBackgroundResource(R.drawable.bg_manga_button);
        return b;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(outline);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        v.setLayoutParams(lp);
        return v;
    }

    private void pickBackground() {
        android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        startActivityForResult(android.content.Intent.createChooser(intent, "Elegir imagen"), REQ_BG);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_BG && resultCode == RESULT_OK && data != null && data.getData() != null) {
            if (bg.copyPickedImage(data.getData())) {
                Toast.makeText(this, "Fondo actualizado", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "No se pudo guardar el fondo", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void applyTheme(String value) {
        // Se aplica al recrear; el sistema usa values / values-night.
        Toast.makeText(this, "Tema guardado. Reinicia la app para aplicarlo por completo.", Toast.LENGTH_SHORT).show();
        recreate();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
