package com.orion.myapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.view.DragEvent;
import android.content.ClipData;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;

import com.orion.myapp.SheetDialog;

/** Extraído de MainActivity. */
final class VideoController {
    private final MainActivity a;

    VideoController(MainActivity activity) {
        this.a = activity;
    }

    // Extrae URLs de <video>, <source>, y elementos media comunes (incluye m3u8/mp4).
    void findVideosToDownload() {
        final MainActivity.Tab t = a.cur();
        String js = "(function(){"
                + "var r=[];"
                + "function add(u){"
                + "  if(!u||typeof u!=='string')return;"
                + "  u=u.trim();"
                + "  if((u.indexOf('http://')===0||u.indexOf('https://')===0)&&r.indexOf(u)<0)r.push(u);"
                + "}"
                + "document.querySelectorAll('video').forEach(function(v){"
                + "  add(v.currentSrc);add(v.src);"
                + "  v.querySelectorAll('source').forEach(function(s){add(s.src);});"
                + "});"
                + "document.querySelectorAll('source[src],a[href]').forEach(function(el){"
                + "  var u=el.src||el.href||'';"
                + "  if(/\\.(mp4|webm|mkv|m3u8|mpd)(\\?|$)/i.test(u)||/m3u8|mpd|video/i.test(u))add(u);"
                + "});"
                + "return r;"
                + "})()";
        t.web.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                showVideoChooser(t, value, snapshotSniffed(t));
            }
        });
    }

    void showVideoChooser(final MainActivity.Tab t, String json, List<String> sniffed) {
        final List<String> urls = new ArrayList<>();
        for (String u : sniffed) {
            if (!urls.contains(u)) urls.add(u);
        }
        try {
            JSONArray arr = new JSONArray(json == null ? "[]" : json);
            for (int i = 0; i < arr.length(); i++) {
                String u = arr.optString(i, "");
                if (!u.isEmpty() && !urls.contains(u)) urls.add(u);
            }
        } catch (JSONException e) {
            // Sin resultados válidos: se usan solo los detectados por la red.
        }
        if (urls.isEmpty()) {
            a.toast("No se encontraron videos en esta página. Reprodúcelo primero e inténtalo de nuevo.");
            return;
        }
        String[] labels = new String[urls.size()];
        for (int i = 0; i < urls.size(); i++) {
            labels[i] = kindOf(urls.get(i)) + " · " + URLUtil.guessFileName(urls.get(i), null, null);
        }
        new AlertDialog.Builder(a)
                .setTitle("Descargar video")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        downloadVideo(t, urls.get(which));
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    List<String> snapshotSniffed(MainActivity.Tab t) {
        synchronized (t.sniffed) {
            return new ArrayList<>(t.sniffed);
        }
    }

    void noteMedia(MainActivity.Tab t, String url) {
        if (t == null || url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        if (!isMediaUrl(url) || t.sniffed.size() >= 40) return;
        t.sniffed.add(url);
    }

    static boolean isMediaUrl(String url) {
        String l = noQuery(url);
        return l.endsWith(".mp4") || l.endsWith(".webm") || l.endsWith(".mkv") || l.endsWith(".mov")
                || l.endsWith(".m3u8") || l.endsWith(".mpd");
    }

    static String noQuery(String url) {
        String u = url;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        return u.toLowerCase(java.util.Locale.ROOT);
    }

    static String kindOf(String url) {
        String l = noQuery(url);
        if (l.endsWith(".m3u8")) return "HLS";
        if (l.endsWith(".mpd")) return "DASH";
        if (l.endsWith(".webm")) return "WEBM";
        if (l.endsWith(".mkv")) return "MKV";
        if (l.endsWith(".mov")) return "MOV";
        return "MP4";
    }

    // Decide cómo descargar cada tipo: HLS dentro de la app, archivos directos con DownloadManager.
    void downloadVideo(MainActivity.Tab t, String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            a.toast("Este video no se puede descargar directamente");
            return;
        }
        String kind = kindOf(url);
        if ("DASH".equals(kind)) {
            a.toast("Este video usa DASH, todavía no es compatible");
            return;
        }
        String ua = t.web.getSettings().getUserAgentString();
        String ref = t.url;
        if ("HLS".equals(kind)) {
            String cookie = CookieManager.getInstance().getCookie(url);
            startHlsDownload(url, ua, ref, cookie, pageBaseName(t));
            return;
        }
        String name = URLUtil.guessFileName(url, null, null);
        if (t.title != null && !t.title.isEmpty() && !"Nueva pestaña".equals(t.title)) {
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".mp4";
            name = safeFileName(t.title) + ext;
        }
        confirmAndDownload(url, ua, null, null, ref, name);
    }

    String pageBaseName(MainActivity.Tab t) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
                .format(new java.util.Date());
        return safeFileName(t.title) + "_" + stamp;
    }

    static String safeFileName(String s) {
        String r = (s == null ? "" : s).replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", "_").trim();
        if (r.length() > 80) r = r.substring(0, 80).trim();
        return r.isEmpty() ? "video" : r;
    }

    void startHlsDownload(final String url, String ua, String ref, String cookie, final String baseName) {
        final File outDir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (outDir == null) {
            a.toast("No hay almacenamiento disponible");
            return;
        }
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(8));
        final TextView status = new TextView(a);
        status.setText("Preparando la descarga…");
        box.addView(status);
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final VideoDownloader dl = new VideoDownloader(ua, ref, cookie);
        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Descargando video")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        dl.cancel();
                    }
                })
                .show();

        final Handler ui = new Handler(Looper.getMainLooper());
        a.io.execute(new Runnable() {
            @Override public void run() {
                dl.run(url, outDir, baseName, new VideoDownloader.Listener() {
                    @Override public void onProgress(final int done, final int total) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                bar.setProgress(done * 100 / total);
                                status.setText(done + " de " + total + " partes");
                            }
                        });
                    }
                    @Override public void onFinished(final File file, final long bytes) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                dlg.dismiss();
                                registerCompleted(file, url);
                                a.toast("Video guardado: " + file.getName());
                            }
                        });
                    }
                    @Override public void onFailed(final String message) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                dlg.dismiss();
                                a.toast(message);
                            }
                        });
                    }
                });
            }
        });
    }

    // Lo deja en la lista de descargas del sistema y en el registro de Orión, con su botón Abrir.
    void registerCompleted(File file, String url) {
        try {
            DownloadManager dm = (DownloadManager) a.getSystemService(MainActivity.DOWNLOAD_SERVICE);
            if (dm == null) return;
            String mime = file.getName().endsWith(".mp4") ? "video/mp4" : "video/mp2t";
            long id = dm.addCompletedDownload(file.getName(), file.getName(), true, mime,
                    file.getAbsolutePath(), file.length(), true);
            a.downloads.add(file.getName(), url, id);
        } catch (IllegalArgumentException | SecurityException e) {
            a.toast("Video guardado en: " + file.getAbsolutePath());
        }
    }

    // Encola la descarga en DownloadManager, con cookies y referer de la página de origen.
    void enqueueDownload(String url, String userAgent, String contentDisposition,
                                 String mimeType, String referer) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            a.toast("Este archivo no se puede descargar directamente");
            return;
        }
        confirmAndDownload(url, userAgent, contentDisposition, mimeType, referer,
                URLUtil.guessFileName(url, contentDisposition, mimeType));
    }

    void confirmAndDownload(final String url, final String userAgent, final String contentDisposition,
                                    final String mimeType, final String referer, final String fileName) {
        new AlertDialog.Builder(a)
                .setTitle("Confirmar descarga")
                .setMessage("¿Descargar este archivo?\n\n" + fileName)
                .setPositiveButton("Descargar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        doEnqueueDownload(url, userAgent, contentDisposition, mimeType, referer, fileName);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    void doEnqueueDownload(final String url, final String userAgent, final String contentDisposition,
                                   final String mimeType, final String referer, final String fileName) {
        if (Build.VERSION.SDK_INT < 29 && a.checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.withPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, false,
                    new Runnable() { @Override public void run() {
                        doEnqueueDownload(url, userAgent, contentDisposition, mimeType, referer, fileName);
                    } },
                    new Runnable() { @Override public void run() { a.toast("Sin permiso para guardar"); } });
            return;
        }
        try {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle(fileName);
            if (mimeType != null) req.setMimeType(mimeType);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) req.addRequestHeader("Cookie", cookie);
            if (userAgent != null) req.addRequestHeader("User-Agent", userAgent);
            if (referer != null && !referer.isEmpty()) req.addRequestHeader("Referer", referer);
            DownloadManager dm = (DownloadManager) a.getSystemService(MainActivity.DOWNLOAD_SERVICE);
            if (dm == null) {
                a.toast("El gestor de descargas no está disponible");
                return;
            }
            long id = dm.enqueue(req);
            a.downloads.add(fileName, url, id);
            a.toast("Descargando " + fileName);
        } catch (IllegalStateException | IllegalArgumentException | SecurityException e) {
            a.toast("No se pudo iniciar la descarga");
        }
    }

    // ---------- Video a pantalla completa ----------
}
