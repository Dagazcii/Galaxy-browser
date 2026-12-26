package com.orion.myapp;

import android.app.Activity;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.json.JSONArray;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bloqueo de anuncios/tracking. Listas en assets + actualización a archivos internos.
 */
public final class AdBlockManager {

    public static final String PREFS = "orion_prefs";
    public static final String KEY_ADBLOCK = "adblock_enabled";
    public static final String KEY_LIST_UPDATED = "adblock_list_updated";
    public static final String KEY_HOST_COUNT = "adblock_host_count";
    public static final String KEY_PATH_COUNT = "adblock_path_count";

    private static final String HOSTS_FILE = "adblock_hosts.txt";
    private static final String PATHS_FILE = "adblock_paths.txt";

    // Fuentes oficiales: id, nombre visible, urls alternativas…
    // id se usa para prefs de activación y conteo por lista.
    private static final String[][] LIST_SOURCES = {
            {
                    "easylist",
                    "EasyList",
                    "https://easylist.to/easylist/easylist.txt",
                    "https://easylist-downloads.adblockplus.org/easylist.txt",
            },
            {
                    "spanish",
                    "Filtros en español (AdGuard)",
                    "https://raw.githubusercontent.com/AdguardTeam/FiltersRegistry/master/filters/filter_9_Spanish/filter.txt",
            },
            {
                    "easyprivacy",
                    "EasyPrivacy",
                    "https://easylist.to/easylist/easyprivacy.txt",
                    "https://easylist-downloads.adblockplus.org/easyprivacy.txt",
            },
            {
                    "antiadblock",
                    "Adblock Warning Removal List",
                    "https://easylist-downloads.adblockplus.org/antiadblockfilters.txt",
                    "https://easylist.to/easylist/antiadblockfilters.txt",
            },
    };

    public static final String KEY_UPDATE_INTERVAL_H = "adblock_update_interval_h";
    public static final String KEY_CUSTOM_URLS = "adblock_custom_urls";
    private static final String KEY_SUB_ENABLED_PREFIX = "adblock_sub_on_";
    private static final String KEY_SUB_COUNT_PREFIX = "adblock_sub_count_";

    private final Activity activity;
    private static volatile Set<String> hosts = new HashSet<>();
    private static volatile PathMatcher paths;
    private static final AtomicBoolean loaded = new AtomicBoolean(false);
    private static final AtomicBoolean loading = new AtomicBoolean(false);
    private static final AtomicBoolean updating = new AtomicBoolean(false);

    public AdBlockManager(Activity activity) {
        this.activity = activity;
        // Las listas (~1,9 MB) solo se cargan si el bloqueo está activo
        if (isEnabled()) ensureLoadedAsync();
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    public boolean isEnabled() {
        return prefs().getBoolean(KEY_ADBLOCK, false);
    }

    public void setEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_ADBLOCK, enabled).apply();
        if (enabled) ensureLoadedAsync();
    }

    public boolean isReady() {
        return loaded.get();
    }

    public boolean isUpdating() {
        return updating.get();
    }

    public int hostCount() {
        int c = prefs().getInt(KEY_HOST_COUNT, 0);
        return c > 0 ? c : hosts.size();
    }

    public int pathCount() {
        int c = prefs().getInt(KEY_PATH_COUNT, 0);
        if (c > 0) return c;
        PathMatcher p = paths;
        return p == null ? 0 : p.size;
    }

    public long lastUpdated() {
        return prefs().getLong(KEY_LIST_UPDATED, 0L);
    }

    public void ensureLoadedAsync() {
        if (loaded.get() || loading.getAndSet(true)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    loadHosts();
                    paths = new PathMatcher(java.util.Arrays.asList(loadPaths()));
                    // Solo escribir conteos si aún no hay actualización online registrada
                    // o si los internos superan lo guardado
                    int hc = hosts.size();
                                        int pc = paths.size;
                    SharedPreferences.Editor ed = prefs().edit();
                    if (prefs().getInt(KEY_HOST_COUNT, 0) < hc) ed.putInt(KEY_HOST_COUNT, hc);
                    if (prefs().getInt(KEY_PATH_COUNT, 0) < pc) ed.putInt(KEY_PATH_COUNT, pc);
                    // Si nunca se actualizó online, al menos refleja assets
                    if (prefs().getInt(KEY_HOST_COUNT, 0) == 0 && hc > 0) {
                        ed.putInt(KEY_HOST_COUNT, hc);
                        ed.putInt(KEY_PATH_COUNT, pc);
                    }
                    ed.apply();
                } catch (Exception ignored) {
                } finally {
                    loaded.set(true);
                    loading.set(false);
                }
            }
        }, "adblock-load").start();
    }

    private File internalFile(String name) {
        return new File(activity.getFilesDir(), name);
    }

    private void loadHosts() throws Exception {
        InputStream in = openListStream(HOSTS_FILE);
        if (in == null) return;
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"), 32 * 1024);
        String line;
        Set<String> next = new HashSet<>(128 * 1024);
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            next.add(line.toLowerCase());
        }
        hosts = next;
        br.close();
    }

    private InputStream openListStream(String name) {
        File f = internalFile(name);
        try {
            if (f.exists() && f.length() > 0) return new FileInputStream(f);
        } catch (Exception ignored) {
        }
        try {
            return activity.getAssets().open(name);
        } catch (Exception e) {
            return null;
        }
    }

    private String[] loadPaths() {
        java.util.ArrayList<String> list = new java.util.ArrayList<>();
        String[] builtin = {
                "/pagead/", "/adsense/", "googlesyndication", "doubleclick",
                "/gtag/", "analytics.js", "fbevents.js", "/beacon", "/pixel/",
                "/vast/", "/vpaid/", "googletagmanager",
        };
        for (String s : builtin) list.add(s);
        try {
            InputStream in = openListStream(PATHS_FILE);
            if (in != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    list.add(line.toLowerCase());
                }
                br.close();
            }
        } catch (Exception ignored) {
        }
        return list.toArray(new String[0]);
    }


    /** Metadatos de una suscripción (builtin o personalizada). */
    public static final class Subscription {
        public final String id;
        public final String displayName;
        public final String url;
        public final boolean enabled;
        public final boolean custom;
        public final int filterCount;
        public Subscription(String id, String displayName, String url, boolean enabled, boolean custom, int filterCount) {
            this.id = id;
            this.displayName = displayName;
            this.url = url;
            this.enabled = enabled;
            this.custom = custom;
            this.filterCount = filterCount;
        }
    }

    public List<Subscription> getSubscriptions() {
        List<Subscription> out = new ArrayList<>();
        for (String[] src : LIST_SOURCES) {
            String id = src[0];
            String name = src[1];
            String url = src.length > 2 ? src[2] : "";
            boolean on = isSubscriptionEnabled(id);
            int count = prefs().getInt(KEY_SUB_COUNT_PREFIX + id, 0);
            out.add(new Subscription(id, name, url, on, false, count));
        }
        for (String url : getCustomUrls()) {
            String id = customId(url);
            String name = shortenUrl(url);
            boolean on = isSubscriptionEnabled(id);
            int count = prefs().getInt(KEY_SUB_COUNT_PREFIX + id, 0);
            out.add(new Subscription(id, name, url, on, true, count));
        }
        return out;
    }

    public boolean isSubscriptionEnabled(String id) {
        // Por defecto activadas
        return prefs().getBoolean(KEY_SUB_ENABLED_PREFIX + id, true);
    }

    public void setSubscriptionEnabled(String id, boolean enabled) {
        prefs().edit().putBoolean(KEY_SUB_ENABLED_PREFIX + id, enabled).apply();
    }

    public int getUpdateIntervalHours() {
        return prefs().getInt(KEY_UPDATE_INTERVAL_H, 24);
    }

    public void setUpdateIntervalHours(int hours) {
        prefs().edit().putInt(KEY_UPDATE_INTERVAL_H, hours).apply();
    }

    public boolean addCustomSubscription(String url) {
        if (url == null) return false;
        url = url.trim();
        if (!(url.startsWith("http://") || url.startsWith("https://"))) return false;
        List<String> cur = getCustomUrls();
        for (String u : cur) {
            if (u.equalsIgnoreCase(url)) return false;
        }
        cur.add(url);
        saveCustomUrls(cur);
        setSubscriptionEnabled(customId(url), true);
        return true;
    }

    public void removeCustomSubscription(String url) {
        List<String> cur = getCustomUrls();
        List<String> next = new ArrayList<>();
        for (String u : cur) {
            if (!u.equalsIgnoreCase(url)) next.add(u);
        }
        saveCustomUrls(next);
        prefs().edit().remove(KEY_SUB_ENABLED_PREFIX + customId(url))
                .remove(KEY_SUB_COUNT_PREFIX + customId(url)).apply();
    }

    private List<String> getCustomUrls() {
        List<String> out = new ArrayList<>();
        String raw = prefs().getString(KEY_CUSTOM_URLS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String u = arr.optString(i, "");
                if (!u.isEmpty()) out.add(u);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void saveCustomUrls(List<String> urls) {
        JSONArray arr = new JSONArray();
        for (String u : urls) arr.put(u);
        prefs().edit().putString(KEY_CUSTOM_URLS, arr.toString()).apply();
    }

    private static String customId(String url) {
        return "custom_" + Integer.toHexString(url.toLowerCase().hashCode());
    }

    private static String shortenUrl(String url) {
        String s = url.replaceFirst("^https?://", "");
        if (s.length() > 52) {
            return s.substring(0, 28) + "…" + s.substring(s.length() - 22);
        }
        return s;
    }

    public interface UpdateCallback {
        void onDone(boolean ok, String message);
        void onProgress(String message);
    }

    public void updateListsAsync(final UpdateCallback cb) {
        if (updating.getAndSet(true)) {
            if (cb != null) {
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        cb.onDone(false, "Ya hay una actualización en curso");
                    }
                });
            }
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                String msg;
                try {
                    Set<String> newHosts = new HashSet<>();
                    Set<String> newPaths = new HashSet<>();
                    Pattern hostRe = Pattern.compile(
                            "^\\|\\|([a-zA-Z0-9.-]+)\\^(\\$(third-party|3p|all|important)(,(third-party|3p|all|important))*)?$");
                    int listsOk = 0;
                    StringBuilder errors = new StringBuilder();

                    // Builtin + custom
                    java.util.List<String[]> allSources = new java.util.ArrayList<>();
                    for (String[] src : LIST_SOURCES) allSources.add(src);
                    for (String curl : getCustomUrls()) {
                        allSources.add(new String[]{ customId(curl), shortenUrl(curl), curl });
                    }

                    java.util.concurrent.ExecutorService pool =
                            java.util.concurrent.Executors.newFixedThreadPool(4);
                    java.util.Map<String, java.util.concurrent.Future<String>> downloads = new java.util.HashMap<>();
                    for (final String[] src : allSources) {
                        if (!isSubscriptionEnabled(src[0])) continue;
                        downloads.put(src[0], pool.submit(new java.util.concurrent.Callable<String>() {
                            @Override public String call() throws Exception {
                                Exception last = new Exception("sin datos");
                                for (int u = 2; u < src.length; u++) {
                                    try {
                                        String text = downloadText(src[u], src[u]);
                                        if (text.length() > 100) return text;
                                    } catch (Exception e) {
                                        last = e;
                                    }
                                }
                                throw last;
                            }
                        }));
                    }
                    pool.shutdown();
                    postProgress(cb, "Estado: descargando listas…");
                    for (String[] src : allSources) {
                        final String id = src[0];
                        final String name = src[1];
                        if (!isSubscriptionEnabled(id)) {
                            postProgress(cb, "Estado: omitiendo " + name + " (desactivada)");
                            continue;
                        }
                        String body = null;
                        Exception last = null;
                        try {
                            body = downloads.get(id).get();
                        } catch (Exception e) {
                            last = e;
                        }
                        if (body == null) {
                            errors.append(name).append(": ")
                                    .append(last == null ? "sin datos" : last.getClass().getSimpleName()
                                            + " " + String.valueOf(last.getMessage()))
                                    .append("; ");
                            continue;
                        }
                        postProgress(cb, "Estado: procesando " + name + "…");
                        int rulesBefore = newHosts.size() + newPaths.size();
                        BufferedReader br = new BufferedReader(new InputStreamReader(
                                new java.io.ByteArrayInputStream(body.getBytes("UTF-8")), "UTF-8"));
                        String line;
                        while ((line = br.readLine()) != null) {
                            line = line.trim();
                            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) continue;
                            if (line.startsWith("@@") || line.contains("##") || line.contains("#@#")) continue;
                            Matcher m = hostRe.matcher(line);
                            if (m.find()) {
                                String h = m.group(1).toLowerCase();
                                while (h.startsWith(".")) h = h.substring(1);
                                if (h.indexOf('.') > 0 && !IPV4.matcher(h).matches()) {
                                    newHosts.add(h);
                                }
                                continue;
                            }
                            if (line.startsWith("/") && line.indexOf('$') < 0 && line.length() > 5 && line.length() < 60 && line.indexOf('*') < 0) {
                                String part = line;
                                int dollar = part.indexOf('$');
                                if (dollar > 0) part = part.substring(0, dollar);
                                part = part.toLowerCase();
                                if (part.contains("/ad") || part.contains("advert") || part.contains("pixel")
                                        || part.contains("analytics") || part.contains("tracking")
                                        || part.contains("doubleclick") || part.contains("pagead")
                                        || part.contains("beacon") || part.contains("sponsor")) {
                                    newPaths.add(part);
                                }
                            }
                        }
                        br.close();
                        listsOk++;
                        int added = (newHosts.size() + newPaths.size()) - rulesBefore;
                        prefs().edit().putInt(KEY_SUB_COUNT_PREFIX + id, Math.max(added, 0)).apply();
                        postProgress(cb, "Estado: " + name + " OK (" + newHosts.size() + " dominios acumulados)");
                    }

                    if (listsOk == 0) {
                        throw new Exception(errors.length() > 0 ? errors.toString() : "No se pudo descargar ninguna lista");
                    }
                    if (newHosts.size() < 100) {
                        throw new Exception("Lista demasiado pequeña (" + newHosts.size()
                                + "). Detalle: " + errors);
                    }

                    postProgress(cb, "Estado: guardando " + newHosts.size() + " dominios…");
                    writeLines(internalFile(HOSTS_FILE), newHosts);
                    writeLines(internalFile(PATHS_FILE), newPaths);
                    hosts = newHosts;
                    java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList(loadPaths()));
                    paths = new PathMatcher(all);
                    long now = System.currentTimeMillis();
                    prefs().edit()
                            .putLong(KEY_LIST_UPDATED, now)
                            .putInt(KEY_HOST_COUNT, newHosts.size())
                            .putInt(KEY_PATH_COUNT, newPaths.size())
                            .apply();
                    loaded.set(true);
                    ok = true;
                    msg = "Listas actualizadas (" + listsOk + "): "
                            + newHosts.size() + " dominios, " + newPaths.size() + " rutas";
                    if (errors.length() > 0) msg += " — avisos: " + errors;
                } catch (Exception e) {
                    String detail = e.getMessage();
                    if (detail == null || detail.isEmpty()) detail = e.getClass().getSimpleName();
                    msg = detail;
                } finally {
                    updating.set(false);
                }
                final boolean fok = ok;
                final String fmsg = msg;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (cb != null) cb.onDone(fok, fmsg);
                    }
                });
            }
        }, "adblock-update").start();
    }

    private void postProgress(final UpdateCallback cb, final String message) {
        if (cb == null) return;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                cb.onProgress(message);
            }
        });
    }

    private static final Pattern IPV4 = Pattern.compile("\\d+\\.\\d+\\.\\d+\\.\\d+");

    /** key identifica la copia guardada; si el servidor responde 304 se reutiliza. */
    private String downloadText(String urlStr, String key) throws Exception {
        URL url = new URL(urlStr);
        File cache = internalFile("list_" + Integer.toHexString(key.hashCode()) + ".txt");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(90000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 OrionBrowser/1.5");
        conn.setRequestProperty("Accept", "text/plain,*/*");
        String etag = prefs().getString("etag_" + key, null);
        if (etag != null && cache.exists()) conn.setRequestProperty("If-None-Match", etag);
        conn.connect();
        int code = conn.getResponseCode();
        // Seguir un redirect manual si hace falta
        if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == 307 || code == 308) {
            String loc = conn.getHeaderField("Location");
            conn.disconnect();
            if (loc != null && !loc.isEmpty()) return downloadText(new URL(url, loc).toString(), key);
            throw new Exception("HTTP " + code + " sin Location");
        }
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
            conn.disconnect();
            try (InputStream saved = new FileInputStream(cache)) {
                ByteArrayOutputStream copy = new ByteArrayOutputStream();
                byte[] b = new byte[16 * 1024];
                int r;
                while ((r = saved.read(b)) >= 0) copy.write(b, 0, r);
                return copy.toString("UTF-8");
            }
        }
        if (code != 200) {
            conn.disconnect();
            throw new Exception("HTTP " + code + " en " + url.getHost());
        }
        InputStream in = conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        int total = 0;
        final int MAX = 8 * 1024 * 1024; // 8 MB tope
        while ((n = in.read(buf)) >= 0) {
            bos.write(buf, 0, n);
            total += n;
            if (total > MAX) {
                in.close();
                conn.disconnect();
                throw new Exception("Respuesta demasiado grande");
            }
        }
        in.close();
        String newTag = conn.getHeaderField("ETag");
        conn.disconnect();
        try (FileOutputStream save = new FileOutputStream(cache)) {
            bos.writeTo(save);
            prefs().edit().putString("etag_" + key, newTag).apply();
        }
        return bos.toString("UTF-8");
    }

    private void writeLines(File file, Set<String> lines) throws Exception {
        File tmp = new File(file.getAbsolutePath() + ".tmp");
        BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"));
        for (String s : lines) {
            w.write(s);
            w.newLine();
        }
        w.close();
        if (file.exists()) file.delete();
        if (!tmp.renameTo(file)) {
            // fallback copy
            FileInputStream in = new FileInputStream(tmp);
            FileOutputStream out = new FileOutputStream(file);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            in.close();
            out.close();
            tmp.delete();
        }
    }

    public boolean isBlocked(String url) {
        if (url == null || !isEnabled()) return false;
        java.net.URI parsed;
        String host;
        String path;
        try {
            parsed = new java.net.URI(url);
            host = parsed.getHost();
            path = parsed.getPath();
            String query = parsed.getQuery();
            if (path == null) path = "";
            if (query != null && !query.isEmpty()) path = path + "?" + query;
        } catch (Exception e) {
            return false;
        }
        if (host == null || host.isEmpty()) return false;
        host = host.toLowerCase();
        path = path.toLowerCase();
        if (hostMatched(host)) return true;
        PathMatcher p = paths;
        return p != null && p.matches(path);
    }

    private boolean hostMatched(String host) {
        Set<String> set = hosts;
        if (set.contains(host)) return true;
        int idx = host.indexOf('.');
        while (idx >= 0 && idx < host.length() - 1) {
            if (set.contains(host.substring(idx + 1))) return true;
            idx = host.indexOf('.', idx + 1);
        }
        return false;
    }
}
