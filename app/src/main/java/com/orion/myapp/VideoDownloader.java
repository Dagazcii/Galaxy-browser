package com.orion.myapp;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Descarga un stream HLS (.m3u8): elige la mejor calidad, baja los segmentos en orden,
 * descifra AES-128 si hace falta y los une en un solo archivo.
 * No soporta directos, DASH (.mpd) ni cifrado DRM; esos casos fallan con un mensaje claro.
 */
final class VideoDownloader {

    interface Listener {
        void onProgress(int done, int total);
        void onFinished(File file, long bytes);
        void onFailed(String message);
    }

    static final int MAX_SEGMENTS = 4000;

    private volatile boolean cancelled;
    private final String userAgent;
    private final String referer;
    private final String cookie;
    private final Map<String, byte[]> keys = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int PARALLEL = 5;

    private static final class Seg {
        final String url;
        final String keyUri;
        final byte[] iv;
        final long seq;

        Seg(String url, String keyUri, byte[] iv, long seq) {
            this.url = url;
            this.keyUri = keyUri;
            this.iv = iv;
            this.seq = seq;
        }
    }

    VideoDownloader(String userAgent, String referer, String cookie) {
        this.userAgent = userAgent;
        this.referer = referer;
        this.cookie = cookie;
    }

    void cancel() {
        cancelled = true;
    }

    /** Ejecutar en un hilo de fondo. Escribe baseName + (.mp4 o .ts) dentro de outDir. */
    private File fetchStream(String playlistUrl, File outDir, String baseName, Listener l)
            throws Exception {
        File out = null;
        try {
            String url = playlistUrl;
            String text = fetchText(url);
            if (text.contains("#EXT-X-STREAM-INF")) {
                url = bestVariant(text, url);
                text = fetchText(url);
            }
            if (!text.contains("#EXTINF") && !text.contains("#EXT-X-MAP")) {
                throw new IOException("No es una lista de video compatible");
            }
            if (!text.contains("#EXT-X-ENDLIST")) {
                throw new IOException("Transmisión en directo: no compatible todavía");
            }
            if (text.contains("#EXT-X-BYTERANGE")) {
                throw new IOException("Rangos de bytes: no compatible todavía");
            }

            String mapUri = null;
            long mediaSeq = 0;
            String keyMethod = "NONE";
            String keyUri = null;
            byte[] keyIv = null;
            List<Seg> segs = new ArrayList<>();
            for (String raw : text.split("\n")) {
                String line = raw.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                    mediaSeq = parseLong(line.substring(line.indexOf(':') + 1));
                } else if (line.startsWith("#EXT-X-MAP:")) {
                    mapUri = resolve(url, attrs(line.substring(line.indexOf(':') + 1)).get("URI"));
                } else if (line.startsWith("#EXT-X-KEY:")) {
                    Map<String, String> a = attrs(line.substring(line.indexOf(':') + 1));
                    String m = a.get("METHOD");
                    if (m == null || "NONE".equals(m)) {
                        keyMethod = "NONE";
                    } else if ("AES-128".equals(m)) {
                        keyMethod = "AES-128";
                        keyUri = resolve(url, a.get("URI"));
                        keyIv = hexIv(a.get("IV"));
                    } else {
                        throw new IOException("Video protegido (" + m + "): no compatible");
                    }
                } else if (!line.startsWith("#")) {
                    segs.add(new Seg(resolve(url, line), "AES-128".equals(keyMethod) ? keyUri : null,
                            "AES-128".equals(keyMethod) ? keyIv : null, mediaSeq + segs.size()));
                }
            }

            int total = segs.size() + (mapUri != null ? 1 : 0);
            if (total == 0) throw new IOException("La lista no tiene segmentos");
            if (total > MAX_SEGMENTS) throw new IOException("Demasiados segmentos para descargar");

            if (!outDir.isDirectory() && !outDir.mkdirs()) throw new IOException("No se pudo crear la carpeta");
            out = new File(outDir, baseName + (mapUri != null ? ".mp4" : ".ts"));
            long bytes = 0;
            int done = 0;
            try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                if (mapUri != null) {
                    byte[] init = fetchBytes(mapUri);
                    os.write(init);
                    bytes += init.length;
                    done++;
                    l.onProgress(done, total);
                }
                // Varios segmentos a la vez, escritos siempre en orden.
                java.util.concurrent.ExecutorService pool =
                        java.util.concurrent.Executors.newFixedThreadPool(PARALLEL);
                try {
                    java.util.ArrayDeque<java.util.concurrent.Future<byte[]>> window = new java.util.ArrayDeque<>();
                    int next = 0;
                    while (next < segs.size() || !window.isEmpty()) {
                        checkCancel();
                        while (next < segs.size() && window.size() < PARALLEL) {
                            final Seg seg = segs.get(next++);
                            window.add(pool.submit(new java.util.concurrent.Callable<byte[]>() {
                                @Override public byte[] call() throws IOException {
                                    return segment(seg);
                                }
                            }));
                        }
                        byte[] data;
                        try {
                            data = window.poll().get();
                        } catch (java.util.concurrent.ExecutionException e) {
                            throw new IOException(e.getCause().getMessage());
                        }
                        os.write(data);
                        bytes += data.length;
                        done++;
                        l.onProgress(done, total);
                    }
                } finally {
                    pool.shutdownNow();
                }
            }
            return out;
        } catch (Exception e) {
            if (out != null) out.delete();
            throw e;
        }
    }

    /** Ejecutar en un hilo de fondo. Si el audio viene aparte, lo une con el video. */
    void run(String playlistUrl, File outDir, String baseName, Listener l) {
        File video = null;
        File audio = null;
        try {
            String master = fetchText(playlistUrl);
            String audioUrl = null;
            if (master.contains("#EXT-X-STREAM-INF")) audioUrl = audioFor(master, playlistUrl);
            video = fetchStream(playlistUrl, outDir, baseName, l);
            File result = video;
            if (audioUrl != null) {
                audio = fetchStream(audioUrl, outDir, baseName + "_audio", l);
                File joined = new File(outDir, baseName + "_av.mp4");
                if (mux(video, audio, joined)) {
                    video.delete();
                    audio.delete();
                    result = joined;
                } else {
                    // Si no se pueden unir, se conservan y registran los dos archivos.
                    joined.delete();
                    l.onFinished(audio, audio.length());
                }
            }
            l.onFinished(result, result.length());
        } catch (Exception e) {
            if (video != null) video.delete();
            if (audio != null) audio.delete();
            if (cancelled) l.onFailed("Descarga cancelada");
            else l.onFailed(e.getMessage() == null ? "Error al descargar el video" : e.getMessage());
        }
    }

    /** Pista de audio externa de la calidad elegida, o null si va dentro del video. */
    private String audioFor(String master, String base) throws IOException {
        String chosen = bestVariant(master, base);
        String group = null;
        String pending = null;
        for (String raw : master.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                pending = attrs(line.substring(line.indexOf(':') + 1)).get("AUDIO");
            } else if (!line.isEmpty() && !line.startsWith("#") && resolve(base, line).equals(chosen)) {
                group = pending;
                break;
            }
        }
        if (group == null) return null;
        String found = null;
        for (String raw : master.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("#EXT-X-MEDIA:")) continue;
            Map<String, String> a = attrs(line.substring(line.indexOf(':') + 1));
            if (!"AUDIO".equals(a.get("TYPE")) || !group.equals(a.get("GROUP-ID")) || a.get("URI") == null) continue;
            if (found == null || "YES".equals(a.get("DEFAULT"))) found = resolve(base, a.get("URI"));
        }
        return found;
    }

    private boolean mux(File video, File audio, File out) {
        android.media.MediaExtractor[] ex = new android.media.MediaExtractor[2];
        android.media.MediaMuxer muxer = null;
        try {
            muxer = new android.media.MediaMuxer(out.getPath(),
                    android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] track = new int[2];
            long start = Long.MAX_VALUE;
            for (int i = 0; i < 2; i++) {
                ex[i] = new android.media.MediaExtractor();
                ex[i].setDataSource((i == 0 ? video : audio).getPath());
                String want = i == 0 ? "video/" : "audio/";
                int found = -1;
                for (int t = 0; t < ex[i].getTrackCount() && found < 0; t++) {
                    String mime = ex[i].getTrackFormat(t).getString(android.media.MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith(want)) found = t;
                }
                if (found < 0) return false;
                ex[i].selectTrack(found);
                track[i] = muxer.addTrack(ex[i].getTrackFormat(found));
                start = Math.min(start, ex[i].getSampleTime());
            }
            muxer.start();
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(8 * 1024 * 1024);
            android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
            for (int i = 0; i < 2; i++) {
                int size;
                while ((size = ex[i].readSampleData(buf, 0)) >= 0) {
                    checkCancel();
                    int flags = (ex[i].getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                            ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    info.set(0, size, Math.max(0, ex[i].getSampleTime() - start), flags);
                    muxer.writeSampleData(track[i], buf, info);
                    ex[i].advance();
                }
            }
            muxer.stop();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            for (android.media.MediaExtractor e : ex) if (e != null) e.release();
            if (muxer != null) try { muxer.release(); } catch (Exception ignored) {}
        }
    }

    /** Baja y descifra un segmento; reintenta dos veces si la red falla. */
    private byte[] segment(Seg s) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                byte[] data = fetchBytes(s.url);
                if (s.keyUri == null) return data;
                return decrypt(data, keyFor(s.keyUri), s.iv != null ? s.iv : ivFromSeq(s.seq));
            } catch (IOException e) {
                if (cancelled || attempt == 3) throw e;
            }
        }
    }

    private HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        if (userAgent != null) c.setRequestProperty("User-Agent", userAgent);
        if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
        if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("Error del servidor (HTTP " + code + ")");
        return c;
    }

    private byte[] fetchBytes(String url) throws IOException {
        checkCancel();
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                checkCancel();
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private String fetchText(String url) throws IOException {
        return new String(fetchBytes(url), "UTF-8");
    }

    private byte[] keyFor(String uri) throws IOException {
        byte[] k = keys.get(uri);
        if (k == null) {
            k = fetchBytes(uri);
            if (k.length != 16) throw new IOException("Clave de cifrado no válida");
            keys.put(uri, k);
        }
        return k;
    }

    // ---------- Utilidades ----------

    private void checkCancel() throws IOException {
        if (cancelled) throw new IOException("cancelado");
    }

    // Elige la variante con mayor BANDWIDTH de una lista maestra.
    static String bestVariant(String text, String base) throws IOException {
        String best = null;
        long bw = -1;
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue;
            long b = parseLong(attrs(line.substring(line.indexOf(':') + 1)).get("BANDWIDTH"));
            for (int j = i + 1; j < lines.length; j++) {
                String u = lines[j].trim();
                if (u.isEmpty() || u.startsWith("#")) continue;
                if (b > bw) {
                    bw = b;
                    best = resolve(base, u);
                }
                break;
            }
        }
        if (best == null) throw new IOException("No hay calidades disponibles");
        return best;
    }

    static Map<String, String> attrs(String s) {
        Map<String, String> m = new HashMap<>();
        java.util.regex.Matcher mt = java.util.regex.Pattern
                .compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)").matcher(s);
        while (mt.find()) {
            String v = mt.group(2);
            if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) v = v.substring(1, v.length() - 1);
            m.put(mt.group(1), v);
        }
        return m;
    }

    static String resolve(String base, String rel) throws IOException {
        if (rel == null) throw new IOException("Falta una dirección en la lista");
        return new URL(new URL(base), rel).toString();
    }

    private static long parseLong(String s) {
        try {
            return s == null ? 0 : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static byte[] hexIv(String iv) {
        if (iv == null) return null;
        String h = iv.trim();
        if (h.startsWith("0x") || h.startsWith("0X")) h = h.substring(2);
        if (h.length() != 32) return null;
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) {
            out[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // IV por defecto de HLS: el número de secuencia del segmento en 16 bytes, big-endian.
    private static byte[] ivFromSeq(long seq) {
        byte[] iv = new byte[16];
        for (int i = 0; i < 8; i++) {
            iv[15 - i] = (byte) (seq >>> (8 * i));
        }
        return iv;
    }

    private static byte[] decrypt(byte[] data, byte[] key, byte[] iv) throws IOException {
        try {
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return c.doFinal(data);
        } catch (Exception e) {
            throw new IOException("No se pudo descifrar un segmento");
        }
    }
}
