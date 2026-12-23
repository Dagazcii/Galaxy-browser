package com.orion.myapp;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Gestiona el fondo de la pantalla de inicio: copia interna, resolución WebP/JPEG
 * optimizado y caché del data-URI.
 *
 * Se mantiene la copia interna (home_background.jpg) como fuente original.
 */
public final class BackgroundManager {

    public static final String PREFS = "orion_prefs";
    public static final String KEY_BG = "home_background";
    public static final String BG_FILE = "home_background.jpg";
    public static final int REQ_BG = 1001;

    private static final int MAX_SIDE = 2160;

    private final Activity activity;
    private String cachedDataUri;
    private long cachedLastModified = -1L;
    private boolean loadPending;

    public BackgroundManager(Activity activity) {
        this.activity = activity;
    }

    public File bgFile() {
        return new File(activity.getFilesDir(), BG_FILE);
    }

    public boolean isCachedValid() {
        File f = bgFile();
        long mod = (f.exists() && f.length() > 0) ? f.lastModified() : -1L;
        return cachedDataUri != null && !loadPending && mod == cachedLastModified;
    }

    public String getCached() {
        return cachedDataUri;
    }

    public boolean isLoadPending() {
        return loadPending;
    }

    public void setLoadPending(boolean v) {
        loadPending = v;
    }

    public void cache(String dataUri) {
        cachedDataUri = dataUri;
        File f = bgFile();
        cachedLastModified = (f.exists() && f.length() > 0) ? f.lastModified() : -1L;
    }

    public void invalidateCache() {
        cachedDataUri = null;
        cachedLastModified = -1L;
    }

    public void removeBackground() {
        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().remove(KEY_BG).apply();
        bgFile().delete();
        invalidateCache();
    }

    // Devuelve BG_FILE si existe copia interna, o la URI guardada (legado) en otro caso.
    private String resolveSource() {
        if (bgFile().exists() && bgFile().length() > 0) return BG_FILE;
        String uriStr = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getString(KEY_BG, null);
        if (uriStr == null || uriStr.isEmpty()) return null;
        return uriStr;
    }

    private InputStream openStream(String uriStr) {
        if (BG_FILE.equals(uriStr)) {
            try {
                return new FileInputStream(bgFile());
            } catch (Exception e) {
                return null;
            }
        }
        try {
            return activity.getContentResolver().openInputStream(Uri.parse(uriStr));
        } catch (Exception e) {
            return null;
        }
    }

    // Copia la imagen elegida a almacenamiento interno.
    public boolean copyPickedImage(Uri picked) {
        InputStream in = null;
        OutputStream out = null;
        try {
            in = activity.getContentResolver().openInputStream(picked);
            if (in == null) return false;
            out = new FileOutputStream(bgFile());
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            out.flush();
            return bgFile().length() > 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) {}
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    public void toast(String msg) {
        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
    }

    /**
     * Imagen de la galería convertida a data-URI JPEG/WebP para usar como fondo.
     * Tope inteligente 2160px lado mayor.
     * JPEG 100 se usa en todos los API (<30) para evitar artefactos WebP que
     * en emuladores/qemú con GLES/EGL anticuos provocan Davey/Gralloc jank.
     * WebP solo como opción futura si se confirma en dispositivo real.
     */
    /**
     * Fondo decodificado para la vista nativa de inicio, reducido a maxSide px.
     * Se devuelve en ARGB_8888 (no HARDWARE) para que el avatar pueda recortarse
     * con clipToOutline sin problema en este entorno.
     */
    public Bitmap loadBitmap(int maxSide) {
        String uriStr = resolveSource();
        if (uriStr == null) return null;
        InputStream in = null;
        try {
            in = openStream(uriStr);
            if (in == null) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            in = null;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) {
                sample *= 2;
            }
            in = openStream(uriStr);
            if (in == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
            in.close();
            in = null;
            if (bmp == null) return null;
            if (bmp.getConfig() == Bitmap.Config.HARDWARE) {
                bmp = bmp.copy(Bitmap.Config.ARGB_8888, false);
            }
            return bmp;
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    public String loadDataUri() {
        String uriStr = resolveSource();
        if (uriStr == null) return null;
        InputStream in = null;
        try {
            in = openStream(uriStr);
            if (in == null) {
                if (!BG_FILE.equals(uriStr)) {
                    activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().remove(KEY_BG).apply();
                }
                return null;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) > MAX_SIDE) {
                sample *= 2;
            }
            in = openStream(uriStr);
            if (in == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
            in.close();
            in = null;
            if (bmp == null) return null;

            int w = bmp.getWidth(), h = bmp.getHeight();
            int maxSide = Math.max(w, h);
            if (maxSide > MAX_SIDE) {
                float scale = (float) MAX_SIDE / maxSide;
                Bitmap scaled = Bitmap.createScaledBitmap(
                        bmp, Math.round(w * scale), Math.round(h * scale), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }

            if (bmp.getConfig() == Bitmap.Config.HARDWARE) {
                bmp = bmp.copy(Bitmap.Config.ARGB_8888, false);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            String mime = "data:image/jpeg;base64,";
            bmp.compress(Bitmap.CompressFormat.JPEG, 95, out);
            String b64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
            return mime + b64;
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }
}
