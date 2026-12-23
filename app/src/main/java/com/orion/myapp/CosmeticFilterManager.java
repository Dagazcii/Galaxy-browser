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
    private final List<String> general = new ArrayList<>();
    private final Map<String, List<String>> byDomain = new HashMap<>();
    private final AtomicBoolean loaded = new AtomicBoolean(false);
    private final AtomicBoolean loading = new AtomicBoolean(false);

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
    private final Map<String, String> jsCache = new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 32;
        }
    };

    public void inject(WebView web, String pageUrl) {
        if (web == null) return;
        if (!loaded.get()) { ensureLoadedAsync(); return; }
        String host = hostOf(pageUrl);
        String js = jsCache.get(host);
        if (js == null) {
            String css = buildCss(pageUrl);
            if (css.isEmpty()) return;
            String escaped = css.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
            js = "(function(){try{var id='orion-cosmetic';var old=document.getElementById(id);"
                    + "if(old)old.remove();var st=document.createElement('style');st.id=id;"
                    + "st.type='text/css';st.appendChild(document.createTextNode(\"" + escaped + "\"));"
                    + "(document.head||document.documentElement).appendChild(st);}catch(e){}})();";
            jsCache.put(host, js);
        }
        web.evaluateJavascript(js, null);
    }

    private static String hostOf(String pageUrl) {
        try {
            String h = android.net.Uri.parse(pageUrl == null ? "" : pageUrl).getHost();
            return h == null ? "" : h.toLowerCase();
        } catch (Exception e) {
            return "";
        }
    }

    private String buildCss(String pageUrl) {
        StringBuilder sb = new StringBuilder();
        List<String> sels = new ArrayList<>(general);
        try {
            String host = android.net.Uri.parse(pageUrl == null ? "" : pageUrl).getHost();
            if (host != null) {
                host = host.toLowerCase();
                // match domain and parent domains
                String h = host;
                while (h != null && !h.isEmpty()) {
                    List<String> extra = byDomain.get(h);
                    if (extra != null) sels.addAll(extra);
                    int i = h.indexOf('.');
                    if (i < 0) break;
                    h = h.substring(i + 1);
                    if (!h.contains(".")) break;
                }
            }
        } catch (Exception ignored) {
        }
        // Batch to avoid huge style sheets issues - still one block
        int n = 0;
        for (String s : sels) {
            if (s == null || s.isEmpty()) continue;
            sb.append(s).append("{display:none!important;}\n");
            n++;
            if (n >= 12000) break;
        }
        return sb.toString();
    }
}
