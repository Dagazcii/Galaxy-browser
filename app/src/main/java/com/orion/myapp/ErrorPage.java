package com.orion.myapp;

import android.webkit.WebView;

/** Página de error con el estilo de Orión. "Reintentar" vuelve a cargar la misma URL. */
final class ErrorPage {
    static final String TITLE = "Orión: sin conexión";

    static void show(WebView web, String url, String reason) {
        String html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                + "<title>" + TITLE + "</title><style>body{margin:0;padding:32px 16px;background:#f4ecd8;"
                + "color:#1b1b1b;font:16px sans-serif}h1{font-size:40px;margin:32px 0 16px}"
                + "p{word-break:break-all}a{display:inline-block;margin-top:16px;padding:16px 32px;"
                + "background:#d7261e;color:#fff;text-decoration:none;font-weight:bold;"
                + "border:2px solid #1b1b1b;border-radius:4px;box-shadow:0 4px 8px #0003}</style>"
                + "<h1>No se pudo abrir</h1><p>" + esc(reason) + "</p><p>" + esc(url)
                + "</p><a href=\"" + esc(url) + "\">Reintentar</a>";
        web.loadDataWithBaseURL(url, html, "text/html", "utf-8", url);
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }
}
