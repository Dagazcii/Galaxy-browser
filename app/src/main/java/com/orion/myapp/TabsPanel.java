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
final class TabsPanel {
    private final MainActivity a;

    TabsPanel(MainActivity activity) {
        this.a = activity;
    }

    static class TabGroup {
        final String id;
        String name;

        TabGroup(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    interface NameCallback {
        void onName(String name);
    }

    final List<TabGroup> groups = new ArrayList<>();
    // Pestaña que se arrastra ahora mismo dentro del panel (null si no hay arrastre).
    MainActivity.Tab dragTab;

    TabGroup findGroup(String id) {
        if (id == null) return null;
        for (TabGroup g : groups) {
            if (id.equals(g.id)) return g;
        }
        return null;
    }

    int tabsInGroup(String id) {
        int n = 0;
        for (MainActivity.Tab t : a.tabs) {
            if (id != null && id.equals(t.groupId)) n++;
        }
        return n;
    }

    // Borra una carpeta solo si se quedó sin pestañas al cerrarla o al sacarle la última.
    void removeGroupIfEmpty(String id) {
        if (id == null) return;
        TabGroup g = findGroup(id);
        if (g != null && tabsInGroup(id) == 0) groups.remove(g);
    }

    TabGroup newGroup(String name) {
        TabGroup g = new TabGroup(String.valueOf(System.nanoTime()), name);
        groups.add(g);
        return g;
    }

    void moveTab(MainActivity.Tab t, String groupId) {
        String old = t.groupId;
        t.groupId = groupId;
        removeGroupIfEmpty(old);
        a.saveSession();
    }

    void askName(String title, final String initial, final NameCallback cb) {
        final EditText input = new EditText(a);
        input.setText(initial);
        input.setSingleLine(true);
        input.setSelectAllOnFocus(true);
        int p = a.dp(16);
        input.setPadding(p, p, p, p);
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Aceptar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        cb.onName(name.isEmpty() ? initial : name);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    boolean startTabDrag(View v, MainActivity.Tab t) {
        dragTab = t;
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(v);
        ClipData clip = ClipData.newPlainText("pestaña", t.url == null ? "" : t.url);
        boolean ok = Build.VERSION.SDK_INT >= 24
                ? v.startDragAndDrop(clip, shadow, t, 0)
                : v.startDrag(clip, shadow, t, 0);
        if (!ok) dragTab = null;
        return ok;
    }

    TextView panelText(String s, int size, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return tv;
    }

    TextView actionButton(String label) {
        TextView t = panelText(label, 13, true, a.getColor(R.color.text));
        t.setGravity(android.view.Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_chip);
        t.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        return t;
    }

    android.widget.GridLayout.LayoutParams gridLp(int w) {
        android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
        lp.width = w;
        lp.height = android.widget.GridLayout.LayoutParams.WRAP_CONTENT;
        lp.setMargins(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
        return lp;
    }

    // Panel de pestañas con carpetas. Arrastra una pestaña sobre una carpeta o sobre otra pestaña para agruparla.
    void showTabsPanel() {
        final String[] open = new String[1]; // carpeta abierta (null = vista principal)

        final LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));

        final LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        content.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final TextView outZone = panelText("Sacar de la carpeta", 13, false, a.getColor(R.color.text_secondary));
        outZone.setGravity(android.view.Gravity.CENTER);
        outZone.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
        outZone.setBackgroundResource(R.drawable.bg_chip);
        outZone.setVisibility(View.GONE);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        outLp.topMargin = a.dp(8);
        content.addView(outZone, outLp);

        final LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = a.dp(8);
        content.addView(actions, actLp);

        final android.widget.GridLayout grid = new android.widget.GridLayout(a);
        grid.setColumnCount(a.tabColumns());
        grid.setUseDefaultMargins(false);
        final android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(grid, new android.widget.ScrollView.LayoutParams(
                android.widget.ScrollView.LayoutParams.MATCH_PARENT,
                android.widget.ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, a.dp(420));
        scrollLp.topMargin = a.dp(8);
        content.addView(scroll, scrollLp);

        final AlertDialog dialog = new AlertDialog.Builder(a)
                .setView(content)
                .setNegativeButton("Cerrar", null)
                .create();

        // Raíz: recibe el fin de cualquier arrastre para olvidar la pestaña arrastrada
        content.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                if (e.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
                if (e.getAction() == DragEvent.ACTION_DRAG_ENDED) {
                    dragTab = null;
                    return true;
                }
                return false;
            }
        });

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override public void run() {
                header.removeAllViews();
                actions.removeAllViews();
                grid.removeAllViews();
                if (open[0] != null && findGroup(open[0]) == null) open[0] = null;
                final TabGroup folder = findGroup(open[0]);
                final int textColor = a.getColor(R.color.text);
                final int subColor = a.getColor(R.color.text_secondary);
                final Runnable rr = render[0];

                // Cabecera
                if (folder == null) {
                    header.addView(panelText("Pestañas (" + a.tabs.size() + ")", 18, true, textColor),
                            new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    TextView back = panelText("\u2039 Volver", 14, true, textColor);
                    back.setPadding(0, a.dp(8), a.dp(12), a.dp(8));
                    back.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            open[0] = null;
                            rr.run();
                        }
                    });
                    header.addView(back);

                    TextView name = panelText(folder.name, 16, true, textColor);
                    name.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            askName("Renombrar carpeta", folder.name, new NameCallback() {
                                @Override public void onName(String n) {
                                    folder.name = n;
                                    a.saveSession();
                                    rr.run();
                                }
                            });
                            return true;
                        }
                    });
                    header.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    TextView ungroup = panelText("Opciones", 13, false, subColor);
                    ungroup.setPadding(a.dp(12), a.dp(8), 0, a.dp(8));
                    ungroup.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showFolderOptions(folder, rr);
                        }
                    });
                    header.addView(ungroup);
                }

                // Zona para sacar una pestaña de la carpeta abierta
                outZone.setVisibility(folder == null ? View.GONE : View.VISIBLE);
                outZone.setOnDragListener(new View.OnDragListener() {
                    @Override public boolean onDrag(View v, DragEvent e) {
                        switch (e.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                            case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                            case DragEvent.ACTION_DRAG_EXITED:
                            case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                            case DragEvent.ACTION_DROP: {
                                v.setAlpha(1f);
                                MainActivity.Tab src = dragTab;
                                dragTab = null;
                                if (src != null) moveTab(src, null);
                                rr.run();
                                return true;
                            }
                        }
                        return false;
                    }
                });

                // Acciones
                TextView newTab = actionButton("+ Pestaña");
                newTab.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!a.canCreateTab()) return;
                        MainActivity.Tab t = a.createTab();
                        if (folder != null) t.groupId = folder.id;
                        a.switchTo(t);
                        a.showStartPage(t);
                        dialog.dismiss();
                    }
                });
                actions.addView(newTab, actionLp());

                TextView newFolder = actionButton("+ Carpeta");
                newFolder.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                            @Override public void onName(String n) {
                                newGroup(n);
                                rr.run();
                            }
                        });
                    }
                });
                // Soltar una pestaña aquí crea una carpeta nueva con ella
                newFolder.setOnDragListener(new View.OnDragListener() {
                    @Override public boolean onDrag(View v, DragEvent e) {
                        switch (e.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                            case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                            case DragEvent.ACTION_DRAG_EXITED:
                            case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                            case DragEvent.ACTION_DROP: {
                                v.setAlpha(1f);
                                final MainActivity.Tab src = dragTab;
                                dragTab = null;
                                if (src == null) return true;
                                askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                                    @Override public void onName(String n) {
                                        TabGroup g = newGroup(n);
                                        moveTab(src, g.id);
                                        rr.run();
                                    }
                                });
                                return true;
                            }
                        }
                        return false;
                    }
                });
                actions.addView(newFolder, actionLp());

                TextView closeAll = actionButton("Cerrar todas");
                closeAll.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new AlertDialog.Builder(a)
                                .setTitle("Cerrar todas las pestañas")
                                .setMessage("Se cerrarán " + a.tabs.size() + " pestañas. ¿Continuar?")
                                .setPositiveButton("Cerrar todas", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        while (a.tabs.size() > 1) a.doCloseTab(a.tabs.get(0));
                                        for (MainActivity.Tab t : a.tabs) t.groupId = null;
                                        groups.clear();
                                        open[0] = null;
                                        a.showStartPage(a.cur());
                                        rr.run();
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });
                actions.addView(closeAll, actionLp());

                // Cuadrícula: carpetas y pestañas sueltas en la vista principal; pestañas de la carpeta dentro
                int w = (a.getResources().getDisplayMetrics().widthPixels - a.dp(64)) / a.tabColumns();
                if (folder == null) {
                    for (TabGroup g : groups) grid.addView(folderCard(g, w, open, rr), gridLp(w));
                    for (MainActivity.Tab t : a.tabs) {
                        if (t.groupId == null) grid.addView(tabCard(t, w, rr, dialog), gridLp(w));
                    }
                } else {
                    for (MainActivity.Tab t : a.tabs) {
                        if (folder.id.equals(t.groupId)) grid.addView(tabCard(t, w, rr, dialog), gridLp(w));
                    }
                    if (tabsInGroup(folder.id) == 0) {
                        TextView hint = panelText("Arrastra pestañas aquí", 13, false, subColor);
                        hint.setSingleLine(false);
                        hint.setGravity(android.view.Gravity.CENTER);
                        hint.setPadding(a.dp(8), a.dp(24), a.dp(8), a.dp(24));
                        grid.addView(hint, gridLp(w * a.tabColumns()));
                    }
                }
            }
        };
        render[0].run();
        dialog.show();
    }

    void showFolderOptions(final TabGroup g, final Runnable rr) {
        String[] opts = {
                "Renombrar",
                "Eliminar carpeta (las pestañas quedan sueltas)",
                "Eliminar carpeta y cerrar sus pestañas"
        };
        new AlertDialog.Builder(a)
                .setTitle(g.name)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            askName("Renombrar carpeta", g.name, new NameCallback() {
                                @Override public void onName(String name) {
                                    g.name = name;
                                    a.saveSession();
                                    rr.run();
                                }
                            });
                        } else if (which == 1) {
                            deleteFolder(g, false);
                            rr.run();
                        } else {
                            new AlertDialog.Builder(a)
                                    .setTitle("Eliminar carpeta y cerrar pestañas")
                                    .setMessage("Se cerrarán " + tabsInGroup(g.id) + " pestañas. ¿Continuar?")
                                    .setPositiveButton("Cerrar", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d2, int w) {
                                            deleteFolder(g, true);
                                            rr.run();
                                        }
                                    })
                                    .setNegativeButton("Cancelar", null)
                                    .show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // Borra la carpeta. Sus pestañas quedan sueltas, o se cierran si closeTabs es true
    // (si es la última pestaña abierta, se queda suelta para no dejar la app sin pestañas).
    void deleteFolder(TabGroup g, boolean closeTabs) {
        for (MainActivity.Tab t : new ArrayList<>(a.tabs)) {
            if (!g.id.equals(t.groupId)) continue;
            if (closeTabs && a.tabs.size() > 1) {
                a.doCloseTab(t);
            } else {
                t.groupId = null;
            }
        }
        groups.remove(g);
        a.saveSession();
    }

    LinearLayout.LayoutParams actionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(a.dp(3), 0, a.dp(3), 0);
        return lp;
    }

    View folderCard(final TabGroup g, int w, final String[] open, final Runnable rr) {
        int n = tabsInGroup(g.id);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
        card.setBackgroundResource(R.drawable.bg_chip);
        card.setClickable(true);
        card.setFocusable(true);
        card.addView(panelText(g.name, 14, true, a.getColor(R.color.text)));
        card.addView(panelText(n == 0 ? "Vacía" : n + (n == 1 ? " pestaña" : " pestañas"),
                12, false, a.getColor(R.color.text_secondary)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                open[0] = g.id;
                rr.run();
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showFolderOptions(g, rr);
                return true;
            }
        });
        // Soltar una pestaña sobre la carpeta la mete dentro
        card.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                switch (e.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP: {
                        v.setAlpha(1f);
                        MainActivity.Tab src = dragTab;
                        dragTab = null;
                        if (src != null) moveTab(src, g.id);
                        rr.run();
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }

    View tabCard(final MainActivity.Tab t, int w, final Runnable rr, final AlertDialog d) {
        boolean current = a.isCurrent(t);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
        if (current) card.setBackground(MangaUi.chipSelected(a));
        else card.setBackgroundResource(R.drawable.bg_chip);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout topRow = new LinearLayout(a);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.ImageView fav = new android.widget.ImageView(a);
        if (t.favicon != null) {
            fav.setImageBitmap(t.favicon);
        } else {
            fav.setImageResource(R.drawable.ic_star);
        }
        fav.setPadding(0, 0, a.dp(8), 0);
        topRow.addView(fav, new LinearLayout.LayoutParams(a.dp(20), a.dp(20)));

        TextView titleView = panelText(t.title == null || t.title.isEmpty() ? "Nueva pestaña" : t.title,
                14, false, a.getColor(R.color.text));
        topRow.addView(titleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeView = new TextView(a);
        closeView.setText("\u00d7");
        closeView.setTextSize(18);
        closeView.setTextColor(a.getColor(R.color.text_secondary));
        closeView.setPadding(a.dp(6), a.dp(2), a.dp(6), a.dp(2));
        closeView.setContentDescription("Cerrar pestaña");
        closeView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                a.closeTab(t);
                rr.run();
            }
        });
        topRow.addView(closeView);
        card.addView(topRow);

        card.addView(panelText(t.url == null || t.url.isEmpty() ? "Página de inicio" : t.url,
                12, false, a.getColor(R.color.text_secondary)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                a.switchTo(t);
                d.dismiss();
            }
        });
        // Mantener pulsada = arrastrar (la X sigue cerrando)
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                return startTabDrag(v, t);
            }
        });
        // Soltar otra pestaña encima: si ya está en carpeta la mete ahí; si no, crea una carpeta con ambas
        card.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                switch (e.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return dragTab != null && dragTab != t;
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP: {
                        v.setAlpha(1f);
                        final MainActivity.Tab src = dragTab;
                        dragTab = null;
                        if (src == null || src == t) return true;
                        if (t.groupId != null) {
                            moveTab(src, t.groupId);
                            rr.run();
                            return true;
                        }
                        askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                            @Override public void onName(String name) {
                                TabGroup g = newGroup(name);
                                moveTab(t, g.id);
                                moveTab(src, g.id);
                                rr.run();
                            }
                        });
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }
}
