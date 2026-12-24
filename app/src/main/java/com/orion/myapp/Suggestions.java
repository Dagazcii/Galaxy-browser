package com.orion.myapp;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListPopupWindow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sugerencias de favoritos e historial bajo la barra de direcciones. */
final class Suggestions {
    interface Opener { void open(String url); }

    private final List<String> urls = new ArrayList<>();
    private final Map<String, String> source = new LinkedHashMap<>();
    private final ListPopupWindow popup;

    Suggestions(final Activity a, final EditText input, final FavoritesManager favorites,
                final HistoryManager history, final Opener opener) {
        popup = new ListPopupWindow(a);
        popup.setAnchorView(input);
        popup.setInputMethodMode(ListPopupWindow.INPUT_METHOD_NEEDED);
        popup.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                popup.dismiss();
                opener.open(urls.get(i));
            }
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int b, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int b, int c, int d) {}
            @Override public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase();
                if (!input.hasFocus() || q.isEmpty()) {
                    popup.dismiss();
                    return;
                }
                // Se lee una sola vez por búsqueda, no en cada letra.
                if (source.isEmpty()) {
                    add(favorites.load());
                    add(history.load());
                }
                urls.clear();
                List<String> labels = new ArrayList<>();
                for (Map.Entry<String, String> it : source.entrySet()) {
                    if ((it.getKey() + " " + it.getValue()).toLowerCase().contains(q)) {
                        urls.add(it.getKey());
                        labels.add(it.getValue() + "\n" + it.getKey());
                        if (urls.size() == 5) break;
                    }
                }
                if (urls.isEmpty()) {
                    popup.dismiss();
                    return;
                }
                popup.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, labels));
                popup.show();
            }
        });
        input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean focused) {
                if (!focused) dismiss();
            }
        });
    }

    private void add(JSONArray list) {
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url");
            if (!url.isEmpty() && !source.containsKey(url)) source.put(url, o.optString("title", url));
        }
    }

    void dismiss() {
        popup.dismiss();
        source.clear();
    }
}
