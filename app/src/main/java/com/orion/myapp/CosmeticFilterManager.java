package com.orion.myapp;

import android.app.Activity;
import android.webkit.WebView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Filtros cosméticos EasyList (##selector): genera CSS e inyecta en el WebView.
 */
public final class CosmeticFilterManager {

    private final Activity activity;
    private static final List<String> general = new ArrayList<>();
    private static final Map<String, List<String>> byDomain = new HashMap<>();
    private static final AtomicBoolean loaded = new AtomicBoolean(false);
    private static final AtomicBoolean loading = new AtomicBoolean(false);

    public CosmeticFilterManager(Activity activity) {
        this.activity = activity;
    }

    public void ensureLoadedAsync() {
        if (loaded.get() || loading.getAndSet(true)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    loadGeneral();
                    loadDomain();
                    // El bloque grande se prepara una sola vez, fuera del hilo de la pantalla.
                    generalJs = styleJs("orion-cosmetic", general);
                } catch (Exception ignored) {
                } finally {
                    loaded.set(true);
                    loading.set(false);
                }
            }
        }, "cosmetic-load").start();
    }

    private void loadGeneral() throws Exception {
        InputStream in = activity.getAssets().open("cosmetic_general.txt");
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"), 16 * 1024);
        String line;
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (!line.isEmpty()) general.add(line);
        }
        br.close();
    }

    private void loadDomain() throws Exception {
        InputStream in = activity.getAssets().open("cosmetic_domain.txt");
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"), 16 * 1024);
        String line;
        while ((line = br.readLine()) != null) {
            int p = line.indexOf('|');
            if (p <= 0) continue;
            String d = line.substring(0, p).trim().toLowerCase();
            String s = line.substring(p + 1).trim();
            if (d.isEmpty() || s.isEmpty()) continue;
            List<String> list = byDomain.get(d);
            if (list == null) {
                list = new ArrayList<>();
                byDomain.put(d, list);
            }
            list.add(s);
        }
        br.close();
    }

    // Caché del script ya generado por sitio (evita reconstruir ~8000 selectores en cada página).
    private static volatile String generalJs;

    public void inject(WebView web, String pageUrl) {
        if (web == null) return;
        if (!loaded.get()) { ensureLoadedAsync(); return; }
        if (generalJs != null) web.evaluateJavascript(generalJs, null);
        List<String> extra = new ArrayList<>();
        String h = hostOf(pageUrl);
        while (h.contains(".")) {
            List<String> list = byDomain.get(h);
            if (list != null) extra.addAll(list);
            h = h.substring(h.indexOf('.') + 1);
        }
        if (!extra.isEmpty()) web.evaluateJavascript(styleJs("orion-cosmetic-site", extra), null);
    }

    private static String styleJs(String id, List<String> selectors) {
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < selectors.size() && i < 12000; i++) {
            css.append(selectors.get(i)).append("{display:none!important;}\n");
        }
        return "(function(){try{if(document.getElementById('" + id + "'))return;"
                + "var st=document.createElement('style');st.id='" + id + "';"
                + "st.appendChild(document.createTextNode(" + org.json.JSONObject.quote(css.toString()) + "));"
                + "(document.head||document.documentElement).appendChild(st);}catch(e){}})();";
    }

    private static String hostOf(String pageUrl) {
        try {
            String h = android.net.Uri.parse(pageUrl == null ? "" : pageUrl).getHost();
            return h == null ? "" : h.toLowerCase();
        } catch (Exception e) {
            return "";
        }
    }


}
