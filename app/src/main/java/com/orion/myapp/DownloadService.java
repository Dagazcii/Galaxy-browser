package com.orion.myapp;

import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Motor de descargas propio: varias conexiones, pausa, reanudación y segundo plano.
 * La lista de trabajos solo se modifica desde el hilo principal.
 */
public class DownloadService extends Service {
    private static final String CHANNEL = "orion_downloads";
    private static final String ACTION_PAUSE = "pause", ACTION_RESUME = "resume",
            ACTION_CANCEL = "cancel", ACTION_WAKE = "wake";
    private static final String STORE = "orion_engine";
    private static final int FOREGROUND_ID = 1, PARTS = 4;
    private static final long MIN_SPLIT = 2 * 1024 * 1024;

    static final class Part {
        long start, end = -1;
        volatile long done;
    }

    static final class Job {
        int id;
        String url, name, mime, ua, referer, cookie, etag;
        volatile long size = -1;
        volatile boolean ranges;
        volatile Object token; // null = parada
        String error;
        final List<Part> parts = new ArrayList<>();
        int active;

        long done() {
            long total = 0;
            synchronized (parts) {
                for (Part p : parts) total += p.done;
            }
            return total;
        }

        String status() {
            String progress = size > 0 ? (done() * 100 / size) + " %" : (done() / 1024) + " KB";
            if (token != null) return "Descargando " + progress;
            return (error != null ? error : "En pausa") + " · " + progress;
        }
    }

    private static final Map<Integer, Job> jobs = new LinkedHashMap<>();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static boolean restored;
    private static int holds;
    private static Context app;
    private boolean ticking;

    // ---------- API para la app ----------

    static void add(Context c, String url, String name, String mime, String ua, String referer, String cookie) {
        restore(c);
        Job j = new Job();
        j.id = (int) (System.currentTimeMillis() % 1000000000) + 10;
        j.url = url;
        j.name = name;
        j.mime = mime;
        j.ua = ua;
        j.referer = referer;
        j.cookie = cookie;
        jobs.put(j.id, j);
        save();
        send(c, ACTION_RESUME, j.id);
    }

    static List<Job> list(Context c) {
        restore(c);
        return new ArrayList<>(jobs.values());
    }

    static void toggle(Context c, Job j) {
        send(c, j.token != null ? ACTION_PAUSE : ACTION_RESUME, j.id);
    }

    static void cancel(Context c, Job j) {
        send(c, ACTION_CANCEL, j.id);
    }

    /** Mantiene viva la app mientras otra descarga (HLS) trabaja. */
    static void hold(Context c) {
        holds++;
        send(c, ACTION_WAKE, 0);
    }

    static void release(Context c) {
        holds = Math.max(0, holds - 1);
        send(c, ACTION_WAKE, 0);
    }

    private static Intent intent(Context c, String action, int id) {
        return new Intent(c, DownloadService.class).setAction(action).putExtra("id", id);
    }

    private static void send(Context c, String action, int id) {
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(intent(c, action, id));
            else c.startService(intent(c, action, id));
        } catch (RuntimeException e) {
            Toast.makeText(c, "Abre Orión para continuar la descarga", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Servicio ----------

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        restore(this);
        if (Build.VERSION.SDK_INT >= 26) {
            manager().createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Descargas", NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = builder().setContentTitle("Orión está descargando")
                .setSmallIcon(android.R.drawable.stat_sys_download).build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(FOREGROUND_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(FOREGROUND_ID, n);
        }
        Job j = i == null ? null : jobs.get(i.getIntExtra("id", 0));
        if (j != null) {
            if (ACTION_PAUSE.equals(i.getAction())) stop(j, null);
            else if (ACTION_RESUME.equals(i.getAction())) start(j);
            else if (ACTION_CANCEL.equals(i.getAction())) {
                j.token = null;
                jobs.remove(j.id);
                partial(j).delete();
                manager().cancel(j.id);
                save();
            }
        }
        if (!ticking) {
            ticking = true;
            tick.run();
        } else {
            stopIfIdle();
        }
        return START_NOT_STICKY;
    }

    // Android 15 limita el tiempo de este tipo de servicio.
    @Override
    public void onTimeout(int startId, int type) {
        for (Job j : jobs.values()) {
            if (j.token != null) stop(j, "Límite de Android: reanuda");
        }
        stopForeground(true);
        stopSelf();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            for (Job j : jobs.values()) {
                if (j.token != null) show(j);
            }
            save();
            if (!stopIfIdle()) ui.postDelayed(this, 1000);
        }
    };

    private boolean stopIfIdle() {
        if (holds > 0) return false;
        for (Job j : jobs.values()) {
            if (j.token != null) return false;
        }
        ui.removeCallbacks(tick);
        ticking = false;
        stopForeground(true);
        stopSelf();
        return true;
    }

    // ---------- Motor ----------

    private void start(final Job j) {
        if (j.token != null) return;
        final Object token = new Object();
        j.token = token;
        j.error = null;
        show(j);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    prepare(j, token);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (j.token == token) launchParts(j, token);
                        }
                    });
                } catch (Exception e) {
                    fail(j, token, e);
                }
            }
        }).start();
    }

    /** Pregunta tamaño y si el servidor admite rangos; solo en el primer intento o sin rangos. */
    private void prepare(Job j, Object token) throws IOException {
        if (!j.parts.isEmpty() && j.ranges && partial(j).exists()) return;
        HttpURLConnection c;
        int code;
        for (int hop = 0; ; hop++) {
            c = open(j);
            c.setRequestProperty("Range", "bytes=0-0");
            code = c.getResponseCode();
            String next = c.getHeaderField("Location");
            if (code < 300 || code >= 400 || next == null || hop >= 5) break;
            // Redirección entre http y https: Java no la sigue solo.
            j.url = new URL(new URL(j.url), next).toString();
            j.cookie = android.webkit.CookieManager.getInstance().getCookie(j.url);
            c.disconnect();
        }
        long size;
        boolean ranges = code == 206;
        if (ranges) {
            String range = c.getHeaderField("Content-Range");
            size = range == null ? -1 : parse(range.substring(range.indexOf('/') + 1));
            ranges = size > 0;
        } else if (code == 200) {
            size = parse(c.getHeaderField("Content-Length"));
        } else {
            c.disconnect();
            throw new IOException("Error HTTP " + code);
        }
        String tag = c.getHeaderField("ETag");
        c.disconnect();
        if (j.token != token) return;
        j.size = size;
        j.ranges = ranges;
        j.etag = tag != null && !tag.startsWith("W/") ? tag : null;
        partial(j).delete();
        int count = ranges && size >= MIN_SPLIT ? PARTS : 1;
        synchronized (j.parts) {
            j.parts.clear();
            for (int i = 0; i < count; i++) {
                Part p = new Part();
                if (ranges) {
                    p.start = size / count * i;
                    p.end = i == count - 1 ? size - 1 : size / count * (i + 1) - 1;
                }
                j.parts.add(p);
            }
        }
    }

    private void launchParts(final Job j, final Object token) {
        j.active = j.parts.size();
        for (final Part p : j.parts) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        fetch(j, p, token);
                        ui.post(new Runnable() {
                            @Override public void run() {
                                if (j.token == token && --j.active == 0) complete(j, token);
                            }
                        });
                    } catch (Exception e) {
                        fail(j, token, e);
                    }
                }
            }).start();
        }
    }

    private void fetch(Job j, Part p, Object token) throws Exception {
        for (int attempt = 1; j.token == token; attempt++) {
            if (j.ranges && p.start + p.done > p.end) return;
            try {
                HttpURLConnection c = open(j);
                if (j.ranges) {
                    c.setRequestProperty("Range", "bytes=" + (p.start + p.done) + "-" + p.end);
                    if (j.etag != null) c.setRequestProperty("If-Range", j.etag);
                } else {
                    p.done = 0;
                }
                int code = c.getResponseCode();
                if (code != (j.ranges ? 206 : 200)) {
                    c.disconnect();
                    throw new IOException("El servidor respondió " + code + "; cancela y vuelve a empezar");
                }
                try (InputStream in = c.getInputStream();
                     RandomAccessFile out = new RandomAccessFile(partial(j), "rw")) {
                    out.seek(p.start + p.done);
                    if (!j.ranges) out.setLength(0);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (j.token != token) return;
                        out.write(buf, 0, n);
                        p.done += n;
                    }
                } finally {
                    c.disconnect();
                }
                long expected = j.ranges ? p.end - p.start + 1 : j.size;
                if (expected < 0 || p.done >= expected) return;
                throw new IOException("Se cortó la conexión");
            } catch (IOException e) {
                if (attempt >= 4) throw e;
                Thread.sleep(1500L * attempt);
            }
        }
    }

    private void fail(final Job j, final Object token, final Exception e) {
        ui.post(new Runnable() {
            @Override public void run() {
                if (j.token == token) {
                    stop(j, e.getMessage() == null ? "Error de red" : e.getMessage());
                }
            }
        });
    }

    private void stop(Job j, String error) {
        j.token = null;
        j.error = error;
        save();
        show(j);
    }

    private void complete(final Job j, final Object token) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final File file = publish(partial(j), j.name);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            j.token = null;
                            jobs.remove(j.id);
                            save();
                            manager().cancel(j.id);
                            register(DownloadService.this, file, j.url, j.mime);
                            stopIfIdle();
                        }
                    });
                } catch (IOException e) {
                    fail(j, token, e);
                }
            }
        }).start();
    }

    // ---------- Archivos ----------

    /** Mueve un archivo terminado a la carpeta Descargas sin pisar otro. */
    static File publish(File source, String name) throws IOException {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No se pudo abrir Descargas");
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        File out = new File(dir, name);
        for (int i = 1; out.exists(); i++) out = new File(dir, base + " (" + i + ")" + ext);
        try (InputStream in = new FileInputStream(source); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
        } catch (IOException e) {
            out.delete();
            throw e;
        }
        source.delete();
        return out;
    }

    static void register(Context c, File file, String url, String mime) {
        try {
            String name = file.getName();
            if (mime == null || mime.isEmpty() || mime.equals("application/octet-stream")) {
                String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase();
                mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            }
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            long id = dm.addCompletedDownload(name, name, true, mime == null ? "*/*" : mime,
                    file.getAbsolutePath(), file.length(), true);
            new DownloadsTracker(c).add(name, url.startsWith("data:") ? "" : url, id);
        } catch (RuntimeException ignored) {
        }
        Toast.makeText(c, "Guardado en Descargas: " + file.getName(), Toast.LENGTH_LONG).show();
    }

    private static File partial(Job j) {
        return new File(app.getExternalFilesDir(null), "parcial_" + j.id);
    }

    private static HttpURLConnection open(Job j) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(j.url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept-Encoding", "identity");
        if (j.ua != null) c.setRequestProperty("User-Agent", j.ua);
        if (j.referer != null) c.setRequestProperty("Referer", j.referer);
        if (j.cookie != null) c.setRequestProperty("Cookie", j.cookie);
        return c;
    }

    private static long parse(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return -1;
        }
    }

    // ---------- Notificaciones ----------

    private NotificationManager manager() {
        return (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    }

    @SuppressWarnings("deprecation")
    private Notification.Builder builder() {
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
    }

    private PendingIntent action(String action, int id) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent i = intent(this, action, id);
        int code = id * 4 + action.length();
        return Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(this, code, i, flags)
                : PendingIntent.getService(this, code, i, flags);
    }

    @SuppressWarnings("deprecation")
    private void show(Job j) {
        boolean running = j.token != null;
        Notification.Builder b = builder().setContentTitle(j.name).setContentText(j.status())
                .setSmallIcon(running ? android.R.drawable.stat_sys_download : android.R.drawable.ic_media_pause)
                .setOnlyAlertOnce(true).setOngoing(running)
                .setProgress(100, j.size > 0 ? (int) (j.done() * 100 / j.size) : 0, running && j.size <= 0)
                .addAction(0, running ? "Pausar" : "Reanudar", action(running ? ACTION_PAUSE : ACTION_RESUME, j.id))
                .addAction(0, "Cancelar", action(ACTION_CANCEL, j.id));
        manager().notify(j.id, b.build());
    }

    // ---------- Persistencia ----------

    private static void restore(Context c) {
        app = c.getApplicationContext();
        if (restored) return;
        restored = true;
        try {
            JSONArray all = new JSONArray(app.getSharedPreferences(STORE, MODE_PRIVATE).getString("jobs", "[]"));
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                Job j = new Job();
                j.id = o.getInt("id");
                j.url = o.getString("url");
                j.name = o.getString("name");
                j.mime = o.optString("mime", null);
                j.ua = o.optString("ua", null);
                j.referer = o.optString("referer", null);
                j.cookie = o.optString("cookie", null);
                j.etag = o.optString("etag", null);
                j.size = o.optLong("size", -1);
                j.ranges = o.optBoolean("ranges");
                JSONArray parts = o.getJSONArray("parts");
                for (int k = 0; k < parts.length(); k++) {
                    JSONArray v = parts.getJSONArray(k);
                    Part p = new Part();
                    p.start = v.getLong(0);
                    p.end = v.getLong(1);
                    p.done = v.getLong(2);
                    j.parts.add(p);
                }
                jobs.put(j.id, j);
            }
        } catch (Exception ignored) {
        }
    }

    private static void save() {
        JSONArray all = new JSONArray();
        try {
            for (Job j : jobs.values()) {
                JSONArray parts = new JSONArray();
                synchronized (j.parts) {
                    for (Part p : j.parts) parts.put(new JSONArray().put(p.start).put(p.end).put(p.done));
                }
                all.put(new JSONObject().put("id", j.id).put("url", j.url).put("name", j.name)
                        .put("mime", j.mime).put("ua", j.ua).put("referer", j.referer)
                        .put("cookie", j.cookie).put("etag", j.etag).put("size", j.size)
                        .put("ranges", j.ranges).put("parts", parts));
            }
        } catch (Exception ignored) {
        }
        app.getSharedPreferences(STORE, MODE_PRIVATE).edit().putString("jobs", all.toString()).apply();
    }
}
