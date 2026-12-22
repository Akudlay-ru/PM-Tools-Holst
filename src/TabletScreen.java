package ru.pmtools.holsttablet;

import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

final class TabletScreen {
    private final TabletUi ui;
    private final SharedPreferences prefs;
    private final Window window;
    private final TabStrip strip;
    private final String panels;
    private WebMessagePort channel;
    private int generation;
    boolean nav, status, zoom;
    int tools;
    private boolean tracking;
    private float startX, startY;

    TabletScreen(TabletUi ui, SharedPreferences prefs, TabStrip strip) {
        this.ui = ui;
        this.strip = strip;
        this.prefs = prefs;
        window = ui.getWindow();
        boolean visible = !prefs.getBoolean("fullscreen", true);
        nav = prefs.getBoolean("showNavigation", visible);
        status = prefs.getBoolean("showStatus", visible);
        zoom = prefs.getBoolean("zoomControls", true);
        tools = prefs.getInt("tools", 0);
        panels = read(ui, "panels.js");
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = window.getAttributes();
            p.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(p);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            // Samsung can grant control only after the window is attached or
            // after leaving split view. Reapply the last request at that point.
            ui.root.post(() -> {
                if (ui.isDestroyed()) return;
                WindowInsetsController c = window.getInsetsController();
                if (c != null) c.addOnControllableInsetsChangedListener((controller, types) -> {
                    if ((types & (WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars())) != 0)
                        ui.root.post(this::applyIfFocused);
                });
            });
            ui.root.setOnApplyWindowInsetsListener((view, insets) -> {
                int types = WindowInsets.Type.ime();
                if (nav) types |= WindowInsets.Type.navigationBars();
                if (status) types |= WindowInsets.Type.statusBars();
                // In split view the system may report a caption inset even with
                // hidden bars. Never add that empty strip to the board.
                boolean shared = ui.isInMultiWindowMode() && !status;
                boolean hasButtons = false;
                if (Build.VERSION.SDK_INT >= 35) {
                    for (Rect r : insets.getBoundingRects(WindowInsets.Type.captionBar()))
                        if (BoardTabs.captionControl(view.getWidth(), r.left, r.right))
                            hasButtons = true;
                }
                boolean merge = shared && strip.atTop() && Build.VERSION.SDK_INT >= 35;
                if (!shared || (hasButtons && !merge))
                    types |= WindowInsets.Type.captionBar();
                Insets padding = insets.getInsets(types);
                view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
                strip.avoidObstructions(insets, merge);
                return WindowInsets.CONSUMED;
            });
        } else {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    static String read(TabletUi ui, String asset) {
        try (InputStream input = ui.getAssets().open(asset)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = input.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException missing) {
            return "";
        }
    }

    void save(WebView web) {
        prefs.edit().putBoolean("zoomControls", zoom).putInt("tools", tools).apply();
        install(web);
    }

    private void applyIfFocused() {
        if (ui.isDestroyed() || !ui.hasWindowFocus()) return;
        bars();
        ui.root.requestApplyInsets();
    }

    void saveBars() {
        prefs.edit().putBoolean("showNavigation", nav).putBoolean("showStatus", status).apply();
        bars();
        ui.root.requestApplyInsets();
        if (Build.VERSION.SDK_INT >= 30) {
            ui.root.removeCallbacks(checkBars);
            ui.root.postDelayed(checkBars, 650);
        }
    }

    private boolean barMismatch() {
        WindowInsets insets = ui.root.getRootWindowInsets();
        return insets != null && !insets.isVisible(WindowInsets.Type.ime()) &&
            (insets.isVisible(WindowInsets.Type.navigationBars()) != nav ||
            insets.isVisible(WindowInsets.Type.statusBars()) != status);
    }

    private final Runnable checkBars = this::verifyBars;
    private void verifyBars() {
        if (ui.isDestroyed() || !ui.hasWindowFocus() || !barMismatch()) return;
        // Retry once after a window or keyboard animation. Never fight a user swipe.
        applyIfFocused();
        ui.root.postDelayed(() -> {
            if (!ui.isDestroyed() && ui.hasWindowFocus() && barMismatch())
                android.widget.Toast.makeText(ui, "В этом режиме Android управляет видимостью системных панелей.",
                    android.widget.Toast.LENGTH_SHORT).show();
        }, 650);
    }

    void bars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = window.getInsetsController();
            if (c == null) return;
            if (Build.VERSION.SDK_INT >= 35) {
                int caption = WindowInsetsController.APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND
                    | WindowInsetsController.APPEARANCE_LIGHT_CAPTION_BARS;
                c.setSystemBarsAppearance(!status && ui.isInMultiWindowMode() ? caption : 0, caption);
            }
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(light, light);
            c.setSystemBarsBehavior(nav && status ? WindowInsetsController.BEHAVIOR_DEFAULT
                : WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            int navigation = WindowInsets.Type.navigationBars(), top = WindowInsets.Type.statusBars();
            int show = (nav ? navigation : 0) | (status ? top : 0);
            int hide = (navigation | top) & ~show;
            if (hide != 0) c.hide(hide);
            if (show != 0) c.show(show);
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (!nav || !status) flags |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            if (!nav) flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!status) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private Rect edge(WebView web) {
        int mid = web.getHeight()/2;
        return new Rect(0, Math.max(0, mid-ui.dp(94)), ui.dp(22), Math.min(web.getHeight(), mid+ui.dp(94)));
    }

    void detach() {
        generation++;
        if (channel != null) channel.close();
        channel = null;
        strip.clearPage();
    }

    void install(WebView web) {
        tracking = false;
        if (web == null) return;
        boolean holst = Navigation.route(web.getUrl()) == Navigation.Route.HOLST;
        strip.reserveGesture(holst && tools == 2);
        if (Build.VERSION.SDK_INT >= 29) {
            web.setSystemGestureExclusionRects(holst && tools != 0
                ? Collections.singletonList(edge(web)) : Collections.emptyList());
        }
        if (!holst || panels.isEmpty()) { detach(); return; }
        int ticket = ++generation;
        web.evaluateJavascript(panels + "(" + tools + "," + zoom + ");", ignored -> {
            if (ticket != generation || Navigation.route(web.getUrl()) != Navigation.Route.HOLST) return;
            if (channel != null) channel.close();
            WebMessagePort[] pair = web.createWebMessageChannel();
            channel = pair[0];
            channel.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override public void onMessage(WebMessagePort from, WebMessage message) {
                    if (ticket == generation && channel != null &&
                            Navigation.route(web.getUrl()) == Navigation.Route.HOLST)
                        strip.geometry(message.getData());
                }
            });
            web.postWebMessage(new WebMessage("holst-tab-layout", new WebMessagePort[]{pair[1]}),
                Uri.parse("https://app.holst.so"));
        });
    }

    private void reveal(WebView web) {
        if (Navigation.route(web.getUrl()) == Navigation.Route.HOLST)
            web.evaluateJavascript("window.__pmToolsPanels && window.__pmToolsPanels.edge()", null);
    }

    boolean swipe(WebView web, MotionEvent e) {
        if (tools != 2) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            startX = e.getX();
            startY = e.getY();
            tracking = edge(web).contains((int)startX, (int)startY)
                && Navigation.route(web.getUrl()) == Navigation.Route.HOLST;
        }
        if (!tracking) return false;
        if (action == MotionEvent.ACTION_UP) {
            float dx = e.getX()-startX, dy = Math.abs(e.getY()-startY);
            if (dx > ui.dp(40) && dx > 1.4f*dy) {
                reveal(web);
            }
            tracking = false;
        } else if (action == MotionEvent.ACTION_CANCEL) tracking = false;
        return true;
    }
}
