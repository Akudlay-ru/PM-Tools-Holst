package ru.pmtools.holsttablet;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class HolstActivity extends TabletUi {
    private enum Mode { BOARD, LIST, EDIT, REMOVE, SETTINGS, CLEAR, ARCHIVE, PHOTO, ABOUT }
    private Mode mode = Mode.BOARD;
    private Boards boards;
    private BoardTabs tabs;
    private TabStrip strip;
    private int tabEdge, tabAlign;
    private boolean tabsVisible;
    private SharedPreferences prefs;
    private WebView web;
    private String opened;
    private final Navigation.Login login = new Navigation.Login();
    private TextView provider;
    private boolean visitedProvider;
    private final Runnable flushSession = () -> IO.execute(CookieManager.getInstance()::flush);
    private FrameLayout stage;
    private ProgressBar progress;
    private TextView hint;
    private boolean failed;
    private RecentBoards<WebView> recent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private PreviewCache disk;
    private boolean captureEnabled, resumed, capturing, settingsFromBoard;
    private TabletScreen screen;
    private LauncherIcons icons;
    private long touchedAt = -10000;
    private static final String PROJECT = "https://github.com/Akudlay-ru/PM-Tools-Holst";
    private int diskMb, captureTicket;
    private volatile int photoTicket;
    private Runnable pendingShot;
    private TextView usage;
    private ProgressBar meter;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CookieManager.getInstance().setAcceptCookie(true);
        prefs = getSharedPreferences("catalog", MODE_PRIVATE);
        boards = readCatalog();
        tabs = new BoardTabs(boards, readTabs());
        tabsVisible = prefs.getBoolean("tabsVisible", true);
        tabEdge = BoardTabs.edge(prefs.getInt("tabEdge", BoardTabs.TOP));
        tabAlign = BoardTabs.align(prefs.getInt("tabAlign", BoardTabs.MIN));
        icons = new LauncherIcons(this);
        recent = new RecentBoards<>(prefs.getInt("recent", 2), WebView::destroy);
        diskMb = PreviewCache.SIZES[PreviewCache.limitIndex(prefs.getInt("diskMb", 64))];
        captureEnabled = prefs.getBoolean("snapshots", false);
        disk = new PreviewCache(new File(getCacheDir(), "board-views"));
        resizeDisk();
        root = new FrameLayout(this);
        root.setKeepScreenOn(prefs.getBoolean("awake", false));
        root.setBackgroundColor(PALE);
        FrameLayout surface = new FrameLayout(this);
        root.addView(surface, MATCH_PARENT, MATCH_PARENT);
        stage = new FrameLayout(this);
        surface.addView(stage, MATCH_PARENT, MATCH_PARENT);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setVisibility(View.GONE);
        surface.addView(progress, new FrameLayout.LayoutParams(MATCH_PARENT, dp(4), Gravity.TOP));
        strip = new TabStrip(this, prefs, () -> readBoardTitle(web), () -> {
            settingsFromBoard = true;
            settings();
        }, this::showList, () -> {
            cancelShot();
            hint.setVisibility(View.GONE);
            edit(-1);
        }, this::chooseBoard, this::closeTab);
        root.addView(strip);
        provider = button("", WHITE, INK, this::cancelLogin);
        provider.setVisibility(View.GONE);
        root.addView(provider, new FrameLayout.LayoutParams(MATCH_PARENT, dp(52), Gravity.TOP));
        hint = label("Нажмите \"Назад\", чтобы сменить доску", 15, WHITE, true);
        hint.setBackground(box(INK, 22));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(20),dp(12),dp(20),dp(12));
        hint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.setMargins(dp(24),0,dp(24),dp(44));
        root.addView(hint, hp);
        overlay = new FrameLayout(this);
        overlay.setElevation(dp(6));
        overlay.setBackgroundColor(0x66112340);
        overlay.setPadding(dp(16),dp(16),dp(16),dp(16));
        overlay.setVisibility(View.GONE);
        root.addView(overlay, MATCH_PARENT, MATCH_PARENT);
        setContentView(root);
        screen = new TabletScreen(this, prefs, strip);
        drawTabs();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        immersive();
        if (state != null || !receive(getIntent())) restoreLastBoard();
        if (!prefs.getBoolean("shown", false) && mode == Mode.BOARD && boards.current() != null) {
            hint.setVisibility(View.VISIBLE);
            hint.setOnClickListener(v -> showList());
            hint.postDelayed(() -> {
                hint.animate().alpha(0).setDuration(250).withEndAction(
                    () -> hint.setVisibility(View.GONE)).start();
                prefs.edit().putBoolean("shown", true).apply();
            }, 5500);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!receive(intent) && Intent.ACTION_MAIN.equals(intent.getAction())) restoreLastBoard();
    }

    private void restoreLastBoard() {
        if (login.active()) return;
        int index = Navigation.restore(boards, prefs.getString("lastBoard", ""));
        if (index < 0) { openSpace(Navigation.HOME); return; }
        photoTicket++;
        overlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        settingsFromBoard = false;
        chooseBoard(index);
    }

    private void openSpace(String url) {
        hint.setVisibility(View.GONE);
        settingsFromBoard = false;
        showBoard();
        load(url, false);
    }

    private void rememberBoard(String url) {
        String board = Navigation.viewedBoard(url);
        if (board.isEmpty() || login.active()) return;
        if (!board.equals(prefs.getString("lastBoard", "")))
            prefs.edit().putString("lastBoard", board).apply();
        // Keep the tab and the live page together when navigating inside Holst.
        if (opened != null && !Boards.sameBoard(opened, board)) {
            int index = Navigation.restore(boards, board);
            tabs.select(index);
            opened = boards.items.get(index).url;
            recent.discard(opened);
            saveCatalog();
        }
    }

    private void readBoardTitle(WebView page) {
        if (page == null || page != web || failed || login.active() || !Boards.sameBoard(opened, page.getUrl())) return;
        String target = opened;
        page.evaluateJavascript("(()=>{if(location.origin!=='https://app.holst.so'||"
            + "!document.querySelector('.board-ui-panels-container,.boardContainer canvas'))return null;"
            + "return [location.pathname,document.title]})()", value -> {
            if (page != web || failed || login.active() || !target.equals(opened)
                    || !Boards.sameBoard(target, page.getUrl()) || value == null || value.length() > 4096) return;
            try {
                JSONArray result = new JSONArray(value);
                if (Boards.sameBoard(target, "https://app.holst.so" + result.getString(0))
                        && boards.updateTitle(target, result.getString(1))) saveCatalog();
            } catch (JSONException ignored) { /* Page still loading. */ }
        });
    }

    private boolean receive(Intent intent) {
        if (intent == null || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0)
            return false;
        String action = intent.getAction();
        boolean share = Intent.ACTION_SEND.equals(action);
        if (!share && !Intent.ACTION_VIEW.equals(action)) return false;
        CharSequence value = null;
        try {
            if (!share) value = intent.getDataString();
            else if ("text/plain".equals(intent.getType())) value = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        } catch (RuntimeException malformed) {
            // Untrusted extras from another application.
        }
        return openIncoming(value, share);
    }

    private boolean openIncoming(CharSequence value, boolean shared) {
        String url = Navigation.incoming(value == null ? null : value.toString(), shared);
        if (url.isEmpty()) {
            String space = Navigation.sharedWorkspace(value == null ? null : value.toString(), shared);
            if (!space.isEmpty()) {
                openSpace(space);
                return true;
            }
            notice("Нужна ссылка на доску, пространство или приглашение с app.holst.so.");
            return false;
        }
        photoTicket++;
        overlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        settingsFromBoard = false;
        chooseBoard(Navigation.accept(boards, url));
        return true;
    }

    private void pasteBoard() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            notice("Скопируйте ссылку на доску в браузере.");
            return;
        }
        ClipData.Item item = clip.getItemAt(0);
        CharSequence text = item.getText();
        if (text == null && item.getUri() != null) text = item.getUri().toString();
        openIncoming(text, true);
    }

    private void linkSettings() {
        Intent settings = new Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
            Uri.parse("package:" + getPackageName()));
        try {
            startActivity(settings);
        } catch (android.content.ActivityNotFoundException | SecurityException ex) {
            notice("В настройках Android выберите Холст и откройте раздел «По умолчанию».");
        }
    }

    private void immersive() {
        if (screen != null) screen.bars();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        refreshWindow();
    }

    @Override public void onMultiWindowModeChanged(boolean multi, Configuration config) {
        super.onMultiWindowModeChanged(multi, config);
        refreshWindow();
    }

    private void refreshWindow() {
        root.post(() -> {
            if (isDestroyed()) return;
            immersive();
            root.requestApplyInsets();
            screen.install(web);
        });
        scheduleShot(2500, 1);
    }

    @Override public void onBackPressed() { back(); }

    @Override public boolean onKeyUp(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_ESCAPE || key == KeyEvent.KEYCODE_MENU
            || key == KeyEvent.KEYCODE_F11) {
            back();
            return true;
        }
        return super.onKeyUp(key, event);
    }

    private void back() {
        if (mode == Mode.BOARD && login.active()) { cancelLogin(); return; }
        if (mode == Mode.CLEAR || mode == Mode.ABOUT) { settings(); return; }
        if (mode == Mode.SETTINGS) { closeSettings(); return; }
        if (mode == Mode.PHOTO) { archive(); return; }
        if (mode == Mode.LIST) {
            if (web == null && !failed) moveTaskToBack(true);
            else showBoard();
        } else showList();
    }

    private Boards readCatalog() {
        String raw = prefs.getString("items", null);
        if (raw == null) return Boards.defaults();
        Boards saved = new Boards();
        try {
            JSONArray entries = new JSONArray(raw);
            for (int i=0; i<entries.length(); i++) {
                JSONArray pair = entries.getJSONArray(i);
                saved.put(-1, pair.getString(0), pair.getString(1));
                saved.current().siteTitle = pair.optString(2, "");
            }
            saved.selected = Math.min(saved.items.size()-1, Math.max(-1, prefs.getInt("index", 0)));
            return saved;
        } catch (JSONException | IllegalArgumentException e) {
            return Boards.defaults();
        }
    }

    private int[] readTabs() {
        String raw = prefs.getString("openTabs", null);
        if (raw == null) return null;
        try {
            JSONArray saved = new JSONArray(raw);
            int[] indices = new int[saved.length()];
            for (int i = 0; i < indices.length; i++) indices[i] = saved.optInt(i, -1);
            return indices;
        } catch (JSONException invalid) {
            return null;
        }
    }

    private void saveCatalog() {
        JSONArray entries = new JSONArray();
        for (Boards.Item item : boards.items)
            entries.put(new JSONArray().put(item.name).put(item.url).put(item.siteTitle));
        JSONArray positions = new JSONArray();
        for (int i = 0; i < tabs.size(); i++) positions.put(tabs.index(i));
        prefs.edit().putString("items", entries.toString()).putInt("index", boards.selected)
            .putString("openTabs", positions.toString()).apply();
        drawTabs();
    }

    private void drawTabs() {
        strip.show(boards, tabs, tabsVisible, tabEdge, tabAlign);
    }

    private void saveTabLayout() {
        prefs.edit().putBoolean("tabsVisible", tabsVisible).putInt("tabEdge", tabEdge)
            .putInt("tabAlign", tabAlign).apply();
        drawTabs();
    }

    private void chooseBoard(int index) {
        hint.setVisibility(View.GONE);
        tabs.select(index);
        saveCatalog();
        openCurrent();
    }

    private void closeTab(int index) {
        String url = boards.items.get(index).url;
        tabs.close(index);
        recent.discard(url);
        if (url.equals(opened)) releaseWeb();
        hint.setVisibility(View.GONE);
        saveCatalog();
        openCurrent();
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    @Override void panel(String title, Runnable dismiss) {
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        super.panel(title, dismiss);
    }

    private void showBoard() {
        hideKeyboard();
        mode = Mode.BOARD;
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        overlay.setVisibility(View.GONE);
        overlay.removeAllViews();
        sheet = null;
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (web != null) web.requestFocus();
        immersive();
        scheduleShot(2200, 0);
    }

    private void showList() {
        settingsFromBoard = false;
        cancelShot();
        hideKeyboard();
        hint.setVisibility(View.GONE);
        mode = Mode.LIST;
        panel("Мои доски", this::back);
        LinearLayout shortcuts = line(false);
        flex(shortcuts, button("+  Ссылка", BLUE, WHITE, () -> edit(-1)));
        shortcuts.addView(new View(this), dp(10), 1);
        flex(shortcuts, button("Настройки", PALE, INK, this::settings));
        add(sheet, shortcuts, 12);
        add(sheet, button("Пространство Holst", SOFT, BLUE, () -> openSpace(Navigation.HOME)), 10);
        if (boards.items.isEmpty()) {
            add(sheet, label("Выберите доску в пространстве или нажмите в браузере «Поделиться» → «Открыть в Холсте».",
                17, MUTED, false), 18);
        }
        for (int i=0; i<boards.items.size(); i++) {
            final int index = i;
            Boards.Item item = boards.items.get(i);
            boolean external = Navigation.route(item.url) == Navigation.Route.BROWSER;
            row(i, item.listName(), external ? "В браузере" : recent.contains(item.url) ? "В памяти" : "",
                item.url.equals(opened) && !failed, () -> {
                if (external) { BrowserLinks.open(this, item.url); return; }
                chooseBoard(index);
            }, () -> edit(index));
        }
        if (captureEnabled) add(sheet, button("Фрагменты без интернета", SOFT, BLUE, this::archive), 12);
        add(sheet, button("Вставить ссылку", SOFT, BLUE, this::pasteBoard), 10);
        if (Build.VERSION.SDK_INT >= 31)
            add(sheet, button("Открывать ссылки в Холсте", PALE, INK, this::linkSettings), 6);
        toggle("Не гасить экран", root.getKeepScreenOn(), enabled -> {
            root.setKeepScreenOn(enabled);
            prefs.edit().putBoolean("awake", enabled).apply();
        });
        LinearLayout footer = line(false);
        if (opened != null && (web != null || failed)) {
            flex(footer, button("Обновить", PALE, INK, this::retry));
            footer.addView(new View(this), dp(10), 1);
        }
        flex(footer, button("Свернуть", PALE, INK, () -> {
            if (web != null || failed) showBoard();
            moveTaskToBack(true);
        }));
        add(sheet, footer, 4);
        add(sheet, button("Выход из приложения", WHITE, RED, this::finishAndRemoveTask), 4);
    }

    private interface CacheJob { void run() throws IOException; }

    private void inCache(CacheJob job) {
        IO.execute(() -> {
            try {
                job.run();
            } catch (IOException | SecurityException ex) {
                main.post(() -> {
                    if (!isDestroyed()) notice("Не удалось обновить кэш. Проверьте свободное место.");
                });
            }
        });
    }

    private void resizeDisk() {
        long bytes = captureEnabled ? (long)diskMb * PreviewCache.MIB : 0;
        inCache(() -> disk.resize(bytes));
    }

    private void inspect(Consumer<PreviewCache.Stats> callback) {
        LinearLayout target = sheet;
        inCache(() -> {
            PreviewCache.Stats stats = disk.inspect();
            main.post(() -> {
                if (!isDestroyed() && target == sheet) callback.accept(stats);
            });
        });
    }

    private void forget(String url) {
        if (Boards.sameBoard(url, prefs.getString("lastBoard", "")))
            prefs.edit().remove("lastBoard").apply();
        cancelShot();
        recent.discard(url);
        if (url.equals(opened)) releaseWeb();
        inCache(() -> disk.forget(url));
    }

    private void updateUsage() {
        inspect(stats -> {
            double mb = stats.bytes / (double)PreviewCache.MIB;
            String used = (mb > 0 && mb < 0.1) ? "< 0,1" :
                String.format(new Locale("ru"), "%.1f", mb);
            usage.setText("Занято " + used + " МБ из " + diskMb + " МБ   •   Фрагментов " +
                stats.entries.size());
            meter.setProgress((int)Math.min(1000, 1000 * mb / diskMb));
        });
    }

    private void closeSettings() {
        if (settingsFromBoard && web != null) showBoard();
        else showList();
    }

    private void about() {
        mode = Mode.ABOUT;
        panel("О программе", this::settings);
        add(sheet, label("Холст для планшета  1.4.3", 21, INK, true), 16);
        add(sheet, label("В приложении можно показывать доски на встречах, быстро переключаться между ними и смотреть сохранённые фрагменты без интернета.", 16, MUTED, false), 12);
        add(sheet, label("Независимый проект Андрея Кудлая. Название и значок Holst принадлежат правообладателю. Лицензия MIT распространяется на код приложения.", 15, MUTED, false), 12);
        add(sheet, button("Проект на GitHub", SOFT, BLUE, () -> BrowserLinks.open(this, PROJECT)), 14);
        add(sheet, label(TabletScreen.read(this, "LICENSE.txt"), 13, MUTED, false), 18);
        add(sheet, button("К настройкам", PALE, INK, this::settings), 12);
    }

    private void settings() {
        cancelShot();
        hideKeyboard();
        hint.setVisibility(View.GONE);
        mode = Mode.SETTINGS;
        panel("Настройки", this::closeSettings);
        add(sheet, label("Вкладки досок", 19, INK, true), 14);
        toggle("Показывать вкладки", tabsVisible, on -> {
            tabsVisible = on;
            saveTabLayout();
        });
        add(sheet, label("Потяните за шесть точек рядом с домиком. Касание точек открывает настройки.", 14, MUTED, false), 4);
        TextView dock = button("Вернуть панель к краю", SOFT, BLUE, () -> {
            strip.dock();
            settings();
        });
        dock.setVisibility(strip.isManual() ? View.VISIBLE : View.GONE);
        add(sheet, dock, 8);
        add(sheet, label("Расположение", 14, MUTED, true), 6);
        LinearLayout alignment = choiceRow(new String[]{"←", "•", "→"}, tabAlign, n -> {
            strip.dock();
            dock.setVisibility(View.GONE);
            tabAlign = n;
            saveTabLayout();
        });
        updateArrows(alignment);
        choices(new String[]{"Сверху", "Снизу", "Слева", "Справа"}, tabEdge, n -> {
            strip.dock();
            dock.setVisibility(View.GONE);
            tabEdge = n;
            updateArrows(alignment);
            saveTabLayout();
        });
        add(sheet, label("Выравнивание", 14, MUTED, true), 14);
        add(sheet, alignment, 10);
        add(sheet, label("Инструменты Holst", 19, INK, true), 14);
        choices(new String[]{"Всегда", "Полоска", "Жест"}, screen.tools, n -> {
            screen.tools = n;
            screen.save(web);
        });
        add(sheet, label("Нажмите полоску или проведите вправо от середины левого края. Касание доски снова скроет панели.", 14, MUTED, false), 8);
        toggle("Кнопки масштаба Holst", screen.zoom, on -> { screen.zoom = on; screen.save(web); });
        add(sheet, label("Экран Android", 19, INK, true), 12);
        toggle("Показывать кнопки навигации", screen.nav, on -> { screen.nav = on; screen.save(web); });
        toggle("Показывать верхнюю шторку", screen.status, on -> { screen.status = on; screen.save(web); });
        add(sheet, label("Для полного экрана выключите обе панели. Если в разделённом режиме остаётся системная полоса, проверьте настройки нескольких окон на планшете.", 14, MUTED, false), 2);
        add(sheet, label("Иконка приложения", 19, INK, true), 16);
        choices(new String[]{"Авторская", "Holst"}, icons.isHolst() ? 1 : 0, n -> {
            try {
                icons.choose(n == 1);
                notice("Значок на рабочем столе обновится через несколько секунд.");
            } catch (RuntimeException error) {
                notice("Не удалось сменить значок.");
                settings();
            }
        }, "launcher", "holst");
        add(sheet, label("Кэш", 22, INK, true), 20);
        TextView liveUsage = label("В памяти сейчас " + recent.size() + " из " + recent.limit(), 14, MUTED, false);
        add(sheet, label("Быстрый возврат", 19, INK, true), 12);
        slider("Лимит фоновых досок", 4, recent.limit(), n -> n == 0 ? "Выкл." : "" + n, n -> {
            recent.resize(n);
            liveUsage.setText("В памяти сейчас " + recent.size() + " из " + recent.limit());
            prefs.edit().putInt("recent", n).apply();
        });
        add(sheet, liveUsage, 0);
        add(sheet, label("Текущая доска не входит в лимит. Если планшет замедляется, уменьшите число досок.",
            14, MUTED, false), 4);
        add(sheet, label("Фрагменты без интернета", 19, INK, true), 18);
        toggle("Сохранять видимые области", captureEnabled, on -> {
            if (!on) { confirmClear(true); return; }
            captureEnabled = true;
            prefs.edit().putBoolean("snapshots", true).apply();
            resizeDisk();
            settings();
        });
        add(sheet, label("После паузы приложение сохраняет изображение видимой части доски в своём кэше на планшете.",
            14, MUTED, false), 0);
        if (captureEnabled) {
            slider("Место на планшете", PreviewCache.SIZES.length-1, PreviewCache.limitIndex(diskMb),
                i -> PreviewCache.SIZES[i] + " МБ", i -> {
                    diskMb = PreviewCache.SIZES[i];
                    prefs.edit().putInt("diskMb", diskMb).apply();
                    resizeDisk();
                    updateUsage();
                });
            meter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            meter.setMax(1000);
            add(sheet, meter, 0);
            usage = label("Подсчёт объёма…", 14, MUTED, false);
            add(sheet, usage, 4);
            add(sheet, label("При нехватке места первыми удаляются старые фрагменты.", 14, MUTED, false), 4);
            updateUsage();
        }
        add(sheet, button("Очистить кэш", PALE, RED, () -> confirmClear(false)), 14);
        add(sheet, button("О программе", PALE, INK, this::about), 10);
        add(sheet, button("Готово", BLUE, WHITE, this::closeSettings), 10);
    }

    private void updateArrows(LinearLayout row) {
        boolean vertical = BoardTabs.vertical(tabEdge);
        String[] symbols = vertical ? new String[]{"↑", "•", "↓"} : new String[]{"←", "•", "→"};
        String[] names = vertical ? new String[]{"Сверху", "По центру", "Снизу"}
            : new String[]{"Слева", "По центру", "Справа"};
        for (int i = 0; i < symbols.length; i++) {
            TextView control = (TextView)row.getChildAt(i);
            control.setText(symbols[i]);
            control.setTextSize(24);
            control.setContentDescription(names[i]);
            control.setTooltipText(names[i]);
        }
    }

    private void confirmClear(boolean disable) {
        mode = Mode.CLEAR;
        panel(disable ? "Отключить сохранение?" : "Очистить кэш?", this::settings);
        String what = disable ? "Сохранённые фрагменты будут удалены с планшета."
            : "Приложение выгрузит фоновые доски, удалит фрагменты и очистит кэш ресурсов WebView.";
        add(sheet, label(what + " Открытая доска, список ссылок и настройки входа сохранятся.",
            16, INK, false), 16);
        add(sheet, button(disable ? "Отключить и удалить" : "Очистить", RED, WHITE, () -> {
            cancelShot();
            if (disable) {
                captureEnabled = false;
                prefs.edit().putBoolean("snapshots", false).apply();
                resizeDisk();
            } else {
                recent.clear();
                WebView owner = web == null ? new WebView(this) : web;
                owner.clearCache(true);
                if (owner != web) owner.destroy();
                inCache(disk::clear);
            }
            settings();
        }), 20);
        add(sheet, button("Отмена", PALE, INK, this::settings), 8);
    }

    private String timestamp(long millis) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT,
            new Locale("ru", "RU")).format(new Date(millis));
    }

    private void archive() {
        photoTicket++;
        overlay.setPadding(dp(16),dp(16),dp(16),dp(16));
        cancelShot();
        hint.setVisibility(View.GONE);
        mode = Mode.ARCHIVE;
        panel("Фрагменты без интернета", this::showList);
        TextView tip = label("Загрузка…", 15, MUTED, false);
        add(sheet, tip, 12);
        inspect(stats -> {
            tip.setText(stats.entries.isEmpty()
                ? "Пока нет фрагментов. Откройте доску и задержитесь на нужном участке на несколько секунд."
                : "Выберите доску. Дата показывает время сохранения последнего фрагмента.");
            for (int i=0; i<boards.items.size(); i++) {
                Boards.Item b = boards.items.get(i);
                ArrayList<PreviewCache.Entry> entries = stats.forBoard(b.url);
                if (entries.isEmpty()) continue;
                String info = timestamp(entries.get(0).time) + "   •   Фрагментов " + entries.size();
                row(i, b.name, info, false, () -> photo(b, entries, 0), null);
            }
        });
    }

    private void photo(Boards.Item board, ArrayList<PreviewCache.Entry> entries, int index) {
        mode = Mode.PHOTO;
        int ticket = ++photoTicket;
        PreviewCache.Entry item = entries.get(index);
        overlay.removeAllViews();
        overlay.setOnClickListener(v -> archive());
        sheet = line(true);
        sheet.setClickable(true);
        sheet.setBackground(box(INK, 16));
        sheet.setClipToOutline(true);
        LinearLayout head = line(false);
        head.setPadding(dp(16),dp(6),dp(6),dp(6));
        LinearLayout info = line(true);
        TextView name = label(board.name, 16, WHITE, true);
        name.setMaxLines(1);
        add(info, name, 0);
        add(info, label("Снимок от " + timestamp(item.time) + "   •   Касание скрывает панели", 13, 0xffc7d7ef, false), 2);
        flex(head, info);
        head.addView(icon("close", "Закрыть", this::archive), dp(48), dp(48));
        add(sheet, head, 0);
        SnapshotView view = new SnapshotView(this);
        sheet.addView(view, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout bar = line(false);
        bar.setPadding(dp(8),dp(6),dp(8),dp(6));
        TextView newer = button("Новее", INK, WHITE, () -> photo(board, entries, index-1));
        TextView older = button("Старее", INK, WHITE, () -> photo(board, entries, index+1));
        newer.setEnabled(index > 0);
        older.setEnabled(index+1 < entries.size());
        newer.setAlpha(newer.isEnabled() ? 1f : .45f);
        older.setAlpha(older.isEnabled() ? 1f : .45f);
        flex(bar, newer);
        TextView count = label((index+1) + " / " + entries.size(), 15, WHITE, true);
        count.setGravity(Gravity.CENTER);
        flex(bar, count);
        flex(bar, older);
        add(sheet, bar, 0);
        view.setOnClickListener(v -> {
            if (ticket != photoTicket || mode != Mode.PHOTO) return;
            boolean hide = head.getVisibility() == View.VISIBLE;
            head.setVisibility(hide ? View.GONE : View.VISIBLE);
            bar.setVisibility(hide ? View.GONE : View.VISIBLE);
            int gap = hide ? 0 : dp(16);
            overlay.setPadding(gap,gap,gap,gap);
            sheet.setClipToOutline(!hide);
        });
        overlay.addView(sheet, MATCH_PARENT, MATCH_PARENT);
        IO.execute(() -> {
            if (ticket != photoTicket) return;
            Bitmap image = BitmapFactory.decodeFile(item.file.getAbsolutePath());
            main.post(() -> {
                if (ticket != photoTicket || isDestroyed()) return;
                if (image == null) {
                    notice("Этот фрагмент уже недоступен.");
                    archive();
                } else view.display(image);
            });
        });
    }

    private void edit(int index) {
        mode = Mode.EDIT;
        boolean fresh = index < 0;
        Boards.Item item = fresh ? null : boards.items.get(index);
        panel(fresh ? "Новая ссылка" : "Изменить ссылку", this::showList);
        add(sheet, label("Доска Holst откроется здесь. Другие HTTPS-ссылки откроются в браузере.", 15, MUTED, false), 12);
        EditText name = field("Название", fresh ? "" : item.name, false);
        EditText url = field("Ссылка или код iframe", fresh ? "" : item.url, true);
        TextView error = label("", 15, RED, false);
        add(sheet, error, 10);
        error.setVisibility(View.GONE);
        add(sheet, button(fresh ? "Добавить и открыть" : "Сохранить", BLUE, WHITE, () -> {
            try {
                int previous = boards.selected;
                boards.put(index, name.getText().toString(), url.getText().toString());
                if (!fresh) tabs.edited(index, item.url);
                if (!fresh && !item.url.equals(boards.items.get(index).url)) forget(item.url);
                String saved = boards.items.get(fresh ? boards.selected : index).url;
                if (Navigation.route(saved) == Navigation.Route.BROWSER) {
                    if (fresh) boards.selected = previous;
                    saveCatalog();
                    if (!fresh && previous == index) openCurrent();
                    else showList();
                    if (fresh) BrowserLinks.open(this, saved);
                    return;
                }
                if (fresh || index == boards.selected) chooseBoard(fresh ? boards.selected : index);
                else { saveCatalog(); showList(); }
            } catch (IllegalArgumentException ex) {
                error.setText(ex.getMessage());
                error.setVisibility(View.VISIBLE);
            }
        }), 18);
        if (!fresh) add(sheet, button("Убрать из списка", WHITE, RED, () -> confirm(index)), 6);
    }

    private void confirm(int index) {
        hideKeyboard();
        mode = Mode.REMOVE;
        panel("Убрать из списка?", this::showList);
        add(sheet, label("Ссылка на доску \"" + boards.items.get(index).name
            + "\" и её сохранённые фрагменты исчезнут с планшета. Сама доска останется в Holst.", 17, INK, false), 14);
        add(sheet, button("Убрать с планшета", RED, WHITE, () -> {
            forget(boards.items.get(index).url);
            tabs.close(index);
            boards.remove(index);
            saveCatalog();
            openCurrent();
        }), 24);
        add(sheet, button("Отмена", PALE, INK, this::showList), 8);
    }

    private void openCurrent() {
        Boards.Item item = boards.current();
        if (item == null || Navigation.route(item.url) != Navigation.Route.HOLST) {
            releaseWeb();
            failed = false;
            stage.removeAllViews();
            progress.setVisibility(View.GONE);
            showList();
            return;
        }
        showBoard();
        if (!item.url.equals(opened) || web == null || failed || Navigation.workspace(web.getUrl())) {
            load(item.url, false);
            rememberBoard(item.url);
        }
    }

    private void retry() {
        showBoard();
        String target = opened != null ? opened : boards.current() == null ? Navigation.HOME : boards.current().url;
        load(target, true);
    }

    private void loginBar(String url) {
        String host = Navigation.Login.secureHost(url);
        boolean visible = login.active() && !host.isEmpty();
        provider.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            String title = Navigation.yandexPage(url) ? "Яндекс ID" : "Вход";
            provider.setText(title + "   ·   " + host + "     ×  Отмена");
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)stage.getLayoutParams();
        int top = visible ? dp(52) : 0;
        if (lp.topMargin != top) {
            lp.topMargin = top;
            stage.setLayoutParams(lp);
        }
    }

    private void cancelLogin() {
        if (!login.active()) return;
        String target = opened;
        login.reset();
        load(target == null ? Navigation.HOME : target, true);
    }

    private void landed(WebView page) {
        if (web != page || failed || !login.active() || !visitedProvider) return;
        String url = page.getUrl();
        if (Navigation.route(url) != Navigation.Route.HOLST) return;
        String pending = login.landed(url);
        if (login.active()) return;
        loginBar(null);
        flushSession.run();
        page.clearHistory();
        if (!pending.isEmpty()) page.loadUrl(pending);
        else rememberBoard(url);
    }

    private void confirmSignInHost(WebView source, String link) {
        String host = Navigation.Login.secureHost(link);
        if (host.isEmpty() || !resumed || mode != Mode.BOARD || isFinishing()) return;
        hideKeyboard();
        new android.app.AlertDialog.Builder(this)
            .setTitle("Продолжить вход в Холсте?")
            .setMessage("Следующая страница входа откроется в этом же окне. Продолжайте, только если узнаёте адрес вашей организации.\n\n" + host)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Продолжить", (dialog, button) -> {
                if (source != web || failed || !resumed || isFinishing() || isDestroyed()
                        || mode != Mode.BOARD || !login.approve(link)) return;
                source.loadUrl(link);
            }).show();
    }

    private boolean route(WebView source, WebResourceRequest request, boolean popup) {
        if (!request.isForMainFrame()) return false;
        if (web != source || isDestroyed()) return true;
        String link = request.getUrl().toString();
        boolean minimize = "pmtools-holst://minimize".equals(link);
        boolean exit = "pmtools-holst://exit".equals(link);
        if (minimize || exit || "pmtools-holst://settings".equals(link)) {
            if (!popup && mode == Mode.BOARD && (request.hasGesture() ||
                    android.os.SystemClock.uptimeMillis() - touchedAt < 1200)
                    && Navigation.route(source.getUrl()) == Navigation.Route.HOLST) {
                if (minimize || exit) {
                    if (resumed) main.post(() -> {
                        if (isFinishing() || isDestroyed() || web != source || !resumed || mode != Mode.BOARD) return;
                        if (exit) finishAndRemoveTask();
                        else moveTaskToBack(true);
                    });
                    return true;
                }
                settingsFromBoard = true;
                settings();
            }
            return true;
        }
        Navigation.Route destination = Navigation.route(link);
        if (destination == Navigation.Route.HOLST) {
            if (popup) source.loadUrl(link);
            return popup;
        }
        if (destination == Navigation.Route.BROWSER && Navigation.yandexPage(link)) {
            if (!login.active() && Navigation.route(source.getUrl()) == Navigation.Route.HOLST
                    && Navigation.startYandex(link) && resumed && mode == Mode.BOARD) {
                cancelShot();
                recent.clear();
                login.begin(opened);
                visitedProvider = false;
                screen.detach();
            }
        }
        // A managed Yandex account may delegate authentication to an employer.
        // Keep the entire chain in this WebView, including the return to Yandex.
        if (login.active()) {
            switch (login.step(link)) {
                case CONTINUE:
                    if (popup) source.loadUrl(link);
                    return popup;
                case CONFIRM:
                    if (visitedProvider && "GET".equalsIgnoreCase(request.getMethod()))
                        confirmSignInHost(source, link);
                    else notice("Не удалось продолжить вход. Вернитесь к форме Яндекса.");
                    return true;
                case BLOCK:
                    notice("Для входа нужен защищённый адрес HTTPS.");
                    return true;
                default:
                    break;
            }
        }
        if (destination == Navigation.Route.BROWSER && resumed && mode == Mode.BOARD) {
            if (Navigation.identityProvider(link)) {
                new android.app.AlertDialog.Builder(this).setTitle("Вход в браузере")
                    .setMessage("Этот вход сохранится только в браузере. Для работы в приложении выберите Яндекс или почту в форме Holst.")
                    .setNegativeButton("Остаться", null)
                    .setPositiveButton("В браузер", (d, which) -> BrowserLinks.open(this, link)).show();
            } else if (popup || request.hasGesture()) {
                BrowserLinks.open(this, link);
            } else {
                new android.app.AlertDialog.Builder(this).setTitle("Открыть в браузере?")
                    .setMessage(request.getUrl().getHost())
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Открыть", (d, which) -> BrowserLinks.open(this, link))
                    .show();
            }
        } else if (destination == Navigation.Route.BLOCK) {
            notice("Поддерживаются только веб-ссылки HTTP и HTTPS.");
        }
        return true;
    }

    // Handle a user-initiated target=_blank without giving an external page access
    // to the Holst WebView. This temporary view only routes the first navigation.
    private boolean popup(WebView parent, boolean gesture, Message result) {
        if (!gesture || parent != web || mode != Mode.BOARD || !resumed) return false;
        WebView child = new WebView(this);
        child.getSettings().setAllowFileAccess(false);
        child.getSettings().setAllowContentAccess(false);
        child.getSettings().setBlockNetworkLoads(true);
        Runnable close = child::destroy;
        child.setWebViewClient(new WebViewClient() {
            private boolean handled;
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (!handled && req.isForMainFrame() && !"about:blank".equals(req.getUrl().toString())) {
                    handled = true;
                    route(parent, req, true);
                    main.removeCallbacks(close);
                    main.post(close);
                }
                return true;
            }
        });
        ((WebView.WebViewTransport)result.obj).setWebView(child);
        result.sendToTarget();
        main.postDelayed(close, 15000);
        return true;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void load(String url, boolean refresh) {
        login.reset();
        loginBar(null);
        screen.detach();
        cancelShot();
        strip.reserveGesture(false);
        WebView parked = recent.take(url);
        if (parked != null && (refresh || !Boards.sameBoard(url, parked.getUrl()))) {
            parked.destroy();
            parked = null;
        }
        if (!refresh && web != null && !failed && web.getProgress() == 100
                && Boards.sameBoard(opened, web.getUrl()) && !url.equals(opened)) {
            web.clearFocus();
            web.onPause();
            stage.removeView(web);
            recent.put(opened, web);
            web = null;
        } else releaseWeb();
        stage.removeAllViews();
        failed = false;
        opened = url;
        if (parked != null) {
            web = parked;
            stage.addView(web, MATCH_PARENT, MATCH_PARENT);
            web.onResume();
            web.requestFocus();
            screen.install(web);
            progress.setVisibility(View.GONE);
            readBoardTitle(web);
            scheduleShot(2000, 1);
            return;
        }
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setSupportMultipleWindows(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(refresh ? WebSettings.LOAD_NO_CACHE : WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // The Holst canvas handles multitouch. Avoid a second browser zoom layer.
        settings.setSupportZoom(false);
        settings.setUseWideViewPort(true);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setOnTouchListener((v, e) -> {
            if (v == web && e.getActionMasked() == MotionEvent.ACTION_UP)
                touchedAt = android.os.SystemClock.uptimeMillis();
            if (v == web && screen.swipe(web, e)) { cancelShot(); return true; }
            if (v == web && captureEnabled) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) cancelShot();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) scheduleShot(2000, 1);
            }
            return false;
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView v, String title) {
                if (v == web && !login.active() && !failed)
                    v.postDelayed(() -> readBoardTitle(v), 300);
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message result) {
                return popup(v, gesture, result);
            }
            @Override public void onProgressChanged(WebView v, int value) {
                if (v != web || failed) return;
                progress.setProgress(value);
                progress.setVisibility(value >= 100 ? View.GONE : View.VISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String location, Bitmap icon) {
                if (v != web) return;
                cancelShot();
                screen.detach();
                if (login.active() && (Navigation.yandexPage(location) ||
                        location != null && location.startsWith(Navigation.HOME + "social-auth/yandex-oauth2")))
                    visitedProvider = true;
                loginBar(location);
            }
            @Override public void doUpdateVisitedHistory(WebView v, String location, boolean reload) {
                if (v != web || failed) return;
                rememberBoard(location);
                if (!login.active() && Boards.sameBoard(opened, location))
                    v.postDelayed(() -> readBoardTitle(v), 600);
                if (login.active() && !reload && (Navigation.workspace(location)
                        || !Navigation.viewedBoard(location).isEmpty()))
                    main.postDelayed(() -> {
                        if (v == web && v.getProgress() == 100 && location.equals(v.getUrl())) landed(v);
                    }, 400);
            }
            @Override public void onPageFinished(WebView v, String location) {
                if (v != web || failed) return;
                if (Navigation.route(v.getUrl()) != Navigation.Route.HOLST) return;
                if (login.active() && location != null && location.equals(v.getUrl())) landed(v);
                rememberBoard(v.getUrl());
                main.removeCallbacks(flushSession);
                main.postDelayed(flushSession, 1000);
                v.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                screen.install(v);
                scheduleShot(6500, 3);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                return route(v, req, false);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError error) {
                if (v != web && req.isForMainFrame()) recent.discardPage(v);
                if (v == web && req.isForMainFrame())
                    problem("Проверьте подключение к интернету и повторите попытку.");
            }
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse r) {
                if (v != web && req.isForMainFrame() && r.getStatusCode() >= 400) recent.discardPage(v);
                if (v == web && req.isForMainFrame() && r.getStatusCode() >= 400)
                    problem("Проверьте ссылку и доступ к доске. Код ответа " + r.getStatusCode() + ".");
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                if (v == web) {
                    releaseWeb();
                    problem("Android остановил просмотр. Откройте доску повторно.");
                } else recent.discardPage(v);
                return true;
            }
        });
        stage.addView(web, MATCH_PARENT, MATCH_PARENT);
        web.loadUrl(url);
    }

    // Test only for a visible board canvas and the absence of dialogs or active forms.
    // No contents, field values, cookies or page markup are returned to Java.
    private static final String VISIBLE_BOARD =
        "(()=>{const shown=e=>e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden';"
        + "if(document.hidden||(document.activeElement&&document.activeElement.matches('input,textarea,[contenteditable=true]')))return false;"
        + "if([...document.querySelectorAll('input[type=password],dialog[open],[role=dialog],[aria-modal=true]')].some(shown))return false;"
        + "return [...document.querySelectorAll('canvas')].some(e=>shown(e)&&e.clientWidth>=innerWidth*.45"
        + "&&e.clientHeight>=innerHeight*.45)})()";

    private void cancelShot() {
        captureTicket++;
        if (pendingShot != null) main.removeCallbacks(pendingShot);
        pendingShot = null;
    }

    private void scheduleShot(int delay, int retries) {
        cancelShot();
        if (!captureEnabled || !resumed || mode != Mode.BOARD || failed || web == null
                || login.active() || !Boards.sameBoard(opened, web.getUrl())) return;
        int ticket = captureTicket;
        pendingShot = () -> {
            if (!canCapture(ticket) || capturing) {
                if (ticket == captureTicket && retries > 0) scheduleShot(3500, retries-1);
                return;
            }
            web.evaluateJavascript(VISIBLE_BOARD, result -> {
                if (!canCapture(ticket)) return;
                if ("true".equals(result)) copyViewport(ticket);
                else if (retries > 0) scheduleShot(3500, retries-1);
            });
        };
        main.postDelayed(pendingShot, delay);
    }

    private boolean canCapture(int ticket) {
        return ticket == captureTicket && resumed && captureEnabled && !failed && mode == Mode.BOARD
            && hasWindowFocus() && web != null && web.isShown() && web.getProgress() == 100
            && hint.getVisibility() != View.VISIBLE && overlay.getVisibility() != View.VISIBLE
            && Boards.sameBoard(opened, web.getUrl());
    }

    private void copyViewport(int ticket) {
        int w = web.getWidth(), h = web.getHeight();
        if (capturing || w < 1 || h < 1) return;
        int[] pos = new int[2];
        web.getLocationInWindow(pos);
        Rect crop = new Rect(pos[0], pos[1], pos[0]+w, pos[1]+h);
        float factor = Math.min(1f, 2048f / Math.max(w, h));
        String url = opened;
        Bitmap frame;
        try {
            frame = Bitmap.createBitmap(Math.max(1, Math.round(w*factor)),
                Math.max(1, Math.round(h*factor)), Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError lowMemory) {
            recent.clear();
            return;
        }
        capturing = true;
        try {
            PixelCopy.request(getWindow(), crop, frame, result -> {
                if (result != PixelCopy.SUCCESS || !canCapture(ticket)) {
                    frame.recycle();
                    capturing = false;
                    return;
                }
                inCache(() -> {
                    try {
                        ByteArrayOutputStream data = new ByteArrayOutputStream();
                        if (frame.compress(Bitmap.CompressFormat.JPEG, 90, data))
                            disk.save(url, data.toByteArray());
                    } finally {
                        frame.recycle();
                        main.post(() -> capturing = false);
                    }
                });
            }, main);
        } catch (IllegalArgumentException ex) {
            frame.recycle();
            capturing = false;
        }
    }

    private void notice(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
    }

    private void problem(String message) {
        if (failed) return;
        cancelShot();
        failed = true;
        login.reset();
        loginBar(null);
        screen.detach();
        progress.setVisibility(View.GONE);
        if (web != null) web.setVisibility(View.GONE);
        LinearLayout body = line(true);
        body.setPadding(dp(24), dp(16), dp(24), dp(16));
        body.setGravity(Gravity.CENTER);
        TextView title = label("Не удалось открыть доску", 24, INK, true);
        title.setGravity(Gravity.CENTER);
        add(body, title, 0);
        TextView text = label(message, 16, MUTED, false);
        text.setGravity(Gravity.CENTER);
        add(body, text, 12);
        add(body, button("Повторить", BLUE, WHITE, this::retry), 24);
        if (captureEnabled) add(body, button("Фрагменты без интернета", WHITE, BLUE, this::archive), 10);
        add(body, button("Мои доски", WHITE, BLUE, this::showList), 10);
        stage.addView(body, new FrameLayout.LayoutParams(Math.min(dp(448),
            getResources().getDisplayMetrics().widthPixels), WRAP_CONTENT, Gravity.CENTER));
    }

    private void releaseWeb() {
        login.reset();
        loginBar(null);
        screen.detach();
        strip.reserveGesture(false);
        WebView old = web;
        web = null;
        opened = null;
        if (old != null) {
            stage.removeView(old);
            old.destroy();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        main.removeCallbacks(flushSession);
        flushSession.run();
        cancelShot();
        if (web != null && !failed) {
            rememberBoard(web.getUrl());
            web.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (web != null && !failed) {
            web.onResume();
            screen.install(web);
        }
        immersive();
        scheduleShot(6500, 2);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (recent != null && level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN)
            recent.clear();
    }

    @Override protected void onDestroy() {
        cancelShot();
        photoTicket++;
        recent.clear();
        releaseWeb();
        super.onDestroy();
    }
}
