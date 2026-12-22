package ru.pmtools.holsttablet;

import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Pinned actions surround a scrollable row or column of open boards. */
final class TabStrip extends FrameLayout {
    private final TabletUi ui;
    private final View home, add;
    private final SharedPreferences prefs;
    private final Runnable boardReady;
    private float manualX, manualY, downX, downY;
    private int startX, startY;
    private final BoardTabs.Hold hold = new BoardTabs.Hold();
    private MotionEvent pendingDown;
    private final Runnable pickup = this::beginDrag;
    private final IntConsumer select, close;
    private final LinearLayout cells;
    private final ArrayList<Rect> system = new ArrayList<>();
    private final ArrayList<Rect> tools = new ArrayList<>();
    private int pageWidth, pageHeight;
    private Boards catalog;
    private BoardTabs tabs;
    private boolean enabled, board, dark, swipe;
    private FrameLayout scroll;
    private View active;
    private int edge = -1, alignment;
    private boolean vertical, reveal;

    TabStrip(TabletUi ui, SharedPreferences prefs, Runnable boardReady, Runnable list, Runnable create,
            IntConsumer select, IntConsumer close) {
        super(ui);
        this.ui = ui;
        this.prefs = prefs;
        this.boardReady = boardReady;
        manualX = prefs.getFloat("tabsX", -1f);
        manualY = prefs.getFloat("tabsY", -1f);
        this.select = select;
        this.close = close;
        setElevation(ui.dp(3));
        setClickable(true);
        setClipToOutline(true);
        setVisibility(GONE);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        home = tool(true, "Мои доски", list);
        add = tool(false, "Новая ссылка", create);
        addView(home);
        addView(add);
        cells = ui.line(false);
        cells.setGravity(Gravity.CENTER);
        paintPanel();
        ui.root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l != or-ol || b-t != ob-ot) {
                endDrag();
                resize();
                v.requestApplyInsets();
            }
        });
    }

    private void beginDrag() {
        if (pendingDown == null || !isShown() || !hold.longPress()) return;
        // Cancel the original child before it can show a tooltip, navigate,
        // or close a tab on release. Ordinary swipes remain with the scroller.
        pendingDown.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(pendingDown);
        clearPending();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        setTranslationZ(ui.dp(2));
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void clearPending() {
        removeCallbacks(pickup);
        if (pendingDown != null) pendingDown.recycle();
        pendingDown = null;
    }

    private void endDrag() {
        clearPending();
        if (hold.dragging) {
            setTranslationX(0);
            setTranslationY(0);
            setTranslationZ(0);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        }
        hold.end();
    }

    @Override protected void onDetachedFromWindow() {
        endDrag();
        super.onDetachedFromWindow();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            endDrag();
            downX = event.getRawX();
            downY = event.getRawY();
            startX = getLeft() - ui.root.getPaddingLeft();
            startY = getTop() - ui.root.getPaddingTop();
            hold.down();
            pendingDown = MotionEvent.obtainNoHistory(event);
            postDelayed(pickup, ViewConfiguration.getLongPressTimeout());
        }
        float dx = event.getRawX()-downX, dy = event.getRawY()-downY;
        if (!hold.dragging) {
            if (action == MotionEvent.ACTION_MOVE)
                hold.move(dx,dy,ViewConfiguration.get(ui).getScaledTouchSlop());
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                    action == MotionEvent.ACTION_POINTER_DOWN) endDrag();
            return super.dispatchTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            endDrag();
            resize();
            return true;
        }
        if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) return true;
        int w = ui.root.getWidth()-ui.root.getPaddingLeft()-ui.root.getPaddingRight();
        int h = ui.root.getHeight()-ui.root.getPaddingTop()-ui.root.getPaddingBottom();
        int gap = ui.dp(8);
        float x = BoardTabs.fraction(startX+Math.round(dx),w,getWidth(),gap);
        float y = BoardTabs.fraction(startY+Math.round(dy),h,getHeight(),gap);
        setTranslationX(BoardTabs.coordinate(x,w,getWidth(),gap)-startX);
        setTranslationY(BoardTabs.coordinate(y,h,getHeight(),gap)-startY);
        if (action == MotionEvent.ACTION_UP) {
            int slop = ViewConfiguration.get(ui).getScaledTouchSlop();
            if (dx*dx+dy*dy <= slop*slop) {
                endDrag();
                resize();
                return true;
            }
            int[] origin = new int[2];
            ui.root.getLocationOnScreen(origin);
            int px = Math.round(event.getRawX()) - origin[0] - ui.root.getPaddingLeft();
            int py = Math.round(event.getRawY()) - origin[1] - ui.root.getPaddingTop();
            int side = BoardTabs.dropEdge(px,py,w,h,ui.dp(48));
            if (BoardTabs.vertical(side) && h < ui.dp(192)) side = BoardTabs.TOP;
            if (BoardTabs.vertical(side) != vertical) {
                int length = desiredLength();
                if (vertical) {
                    x = BoardTabs.fraction(px-length/2,w,length,gap);
                    y = BoardTabs.fraction(py-ui.dp(22),h,ui.dp(44),gap);
                } else y = BoardTabs.fraction(py-length/2,h,length,gap);
            }
            if (BoardTabs.vertical(side)) x = side == BoardTabs.LEFT ? 0f : 1f;
            manualX = x;
            manualY = y;
            prefs.edit().putFloat("tabsX",x).putFloat("tabsY",y).putInt("tabEdge",side).apply();
            endDrag();
            show(catalog,tabs,enabled,side,alignment);
        }
        return true;
    }

    private int desiredLength() {
        return ui.dp(80+162) + Math.max(0,cells.getChildCount()-1)*ui.dp(124);
    }

    private View tool(boolean house, String name, Runnable click) {
        View v = new View(ui) {
            final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                c.translate(getWidth()/2f, getHeight()/2f);
                c.scale(ui.dp(20)/20f, ui.dp(20)/20f);
                pen.setStyle(Paint.Style.STROKE);
                pen.setColor(dark ? 0xffe6e6ec : 0xff303751);
                pen.setStrokeCap(Paint.Cap.ROUND);
                pen.setStrokeWidth(1.65f);
                if (house) {
                    c.drawLines(new float[]{-8,-2, 0,-9, 0,-9, 8,-2, -8,-2, -8,8,
                        8,-2, 8,8, -8,8, -2,8, 2,8, 8,8, -2,8, -2,1, -2,1, 2,1, 2,1, 2,8}, pen);
                } else {
                    c.drawLine(-7,0,7,0,pen);
                    c.drawLine(0,-7,0,7,pen);
                }
            }
        };
        v.setTooltipText(name);
        v.setContentDescription(name);
        ui.action(v, Color.TRANSPARENT, click);
        return v;
    }

    void show(Boards boards, BoardTabs tabs, boolean enabled, int position, int align) {
        catalog = boards;
        this.tabs = tabs;
        this.enabled = enabled && tabs.size() > 0;
        if (edge != position) {
            setPadding(0, 0, 0, 0);
            if (scroll != null) {
                scroll.removeView(cells);
                removeView(scroll);
            }
            edge = position;
            vertical = BoardTabs.vertical(edge);
            cells.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            scroll = vertical ? new ScrollView(ui) : new HorizontalScrollView(ui);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(cells, vertical ? MATCH_PARENT : WRAP_CONTENT,
                vertical ? WRAP_CONTENT : MATCH_PARENT);
            addView(scroll);
        }
        alignment = align;
        paintPanel();
        cells.removeAllViews();
        active = null;
        if (this.enabled) {
            for (int t = 0; t < tabs.size(); t++) {
                int i = tabs.index(t);
                addTab(i, boards.items.get(i).label(), i == boards.selected);
            }
        }
        resize();
        reveal = true;
        requestLayout();
        ui.root.requestApplyInsets();
    }

    private void paintPanel() {
        GradientDrawable bg = ui.box(dark ? 0xff252527 : Color.WHITE, 8);
        bg.setStroke(Math.max(1, ui.dp(1)), dark ? 0xff424246 : 0xffdce0e8);
        setBackground(bg);
        home.invalidate();
        add.invalidate();
    }

    // Rotate the label inside a normally measured touch target. The close
    // button, scroll direction and accessibility hit boxes stay upright.
    private View rotated(TextView label) {
        FrameLayout host = new FrameLayout(ui) {
            @Override protected void onMeasure(int width, int height) {
                int w = MeasureSpec.getSize(width), h = MeasureSpec.getSize(height);
                setMeasuredDimension(w,h);
                label.measure(MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY));
            }
            @Override protected void onLayout(boolean change, int l, int t, int r, int b) {
                int w = r-l, h = b-t, x = (w-h)/2, y = (h-w)/2;
                label.layout(x, y, x+h, y+w);
            }
        };
        label.setRotation(BoardTabs.rotation(edge));
        host.addView(label);
        return host;
    }

    private void addTab(int index, String title, boolean selected) {
        LinearLayout cell = ui.line(vertical);
        cell.setGravity(Gravity.CENTER);
        if (selected) cell.setBackground(ui.box(dark ? 0xff393956 : 0xffe9ebff, 7));
        int ink = selected ? (dark ? 0xffc7caff : 0xff403bef) : (dark ? 0xffe9e9ee : 0xff373f56);
        TextView name = ui.label(title, 14, ink, selected);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        name.setSelected(selected);
        name.setTooltipText(title);
        name.setContentDescription(title + (selected ? ", текущая вкладка" : ", вкладка"));
        ui.action(name, Color.TRANSPARENT, () -> select.accept(index));
        cell.addView(vertical ? rotated(name) : name,
            new LinearLayout.LayoutParams(vertical ? MATCH_PARENT : 0, vertical ? 0 : MATCH_PARENT, 1));
        if (selected) {
            active = cell;
            TextView x = ui.label("×", 21, ink, false);
            x.setGravity(Gravity.CENTER);
            x.setContentDescription("Закрыть вкладку " + title);
            x.setTooltipText("Закрыть вкладку");
            ui.action(x, Color.TRANSPARENT, () -> close.accept(index));
            cell.addView(x, vertical ? MATCH_PARENT : ui.dp(36), vertical ? ui.dp(36) : MATCH_PARENT);
        }
        int size = ui.dp(selected ? 162 : 124);
        cells.addView(cell, vertical ? MATCH_PARENT : size, vertical ? size : MATCH_PARENT);
    }

    boolean atTop() { return enabled && edge == BoardTabs.TOP; }

    void clearPage() {
        endDrag();
        board = false;
        tools.clear();
        setVisibility(GONE);
    }

    void geometry(String message) {
        if (message == null || message.length() > 8192) return;
        try {
            JSONArray a = new JSONArray(message);
            if (a.length() < 4 || a.length() > 516 || a.length()%4 != 0) return;
            int w = a.getInt(0), h = a.getInt(1);
            if (w < 1 || h < 1 || w > 32768 || h > 32768) return;
            ArrayList<Rect> next = new ArrayList<>();
            for (int i = 4; i < a.length(); i += 4) {
                Rect rect = new Rect(a.getInt(i),a.getInt(i+1),a.getInt(i+2),a.getInt(i+3));
                if (rect.intersect(0,0,w,h)) next.add(rect);
            }
            boolean theme = a.getInt(3) == 1;
            boolean wasVisible = board;
            board = a.getInt(2) == 1;
            if (board && !wasVisible) post(boardReady);
            pageWidth = w;
            pageHeight = h;
            tools.clear();
            tools.addAll(next);
            if (theme != dark && catalog != null) {
                dark = theme;
                show(catalog, tabs, enabled, edge, alignment);
            } else resize();
        } catch (JSONException invalid) { clearPage(); }
    }

    void avoidObstructions(WindowInsets insets, boolean merge) {
        system.clear();
        if (insets.getDisplayCutout() != null)
            for (Rect r : insets.getDisplayCutout().getBoundingRects()) system.add(new Rect(r));
        if (Build.VERSION.SDK_INT >= 35 && merge)
            for (Rect r : insets.getBoundingRects(WindowInsets.Type.captionBar()))
                if (r.width() < ui.root.getWidth()) system.add(new Rect(r));
        resize();
    }

    void reserveGesture(boolean reserve) {
        swipe = reserve;
        resize();
    }

    private void resize() {
        if (!enabled || !board || catalog == null) {
            endDrag();
            setVisibility(GONE);
            return;
        }
        if (hold.dragging || pendingDown != null) return;
        int left = ui.root.getPaddingLeft(), top = ui.root.getPaddingTop();
        int w = ui.root.getWidth() - left - ui.root.getPaddingRight();
        int h = ui.root.getHeight() - top - ui.root.getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        ArrayList<int[]> obstacles = new ArrayList<>();
        for (Rect r : system) obstacles.add(new int[]{r.left-left, r.top-top, r.right-left, r.bottom-top});
        float sx = (float)w/pageWidth, sy = (float)h/pageHeight;
        for (Rect r : tools) obstacles.add(new int[]{(int)(sx*r.left), (int)(sy*r.top),
            (int)Math.ceil(sx*r.right), (int)Math.ceil(sy*r.bottom)});
        if (swipe) obstacles.add(new int[]{0,h/2-ui.dp(94),ui.dp(22),h/2+ui.dp(94)});
        int desired = desiredLength();
        int[] p = BoardTabs.placement(w,h,edge,alignment,ui.dp(44),ui.dp(8),desired,ui.dp(176),obstacles,manualX,manualY);
        if (p == null) { setVisibility(GONE); return; }
        LayoutParams lp = (LayoutParams)getLayoutParams();
        if (lp == null || lp.width != p[2] || lp.height != p[3] || lp.leftMargin != p[0] || lp.topMargin != p[1]) {
            lp = new LayoutParams(p[2],p[3],Gravity.LEFT | Gravity.TOP);
            lp.leftMargin = p[0];
            lp.topMargin = p[1];
            setLayoutParams(lp);
            reveal = true;
        }
        setVisibility(VISIBLE);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w), height = MeasureSpec.getSize(h);
        setMeasuredDimension(width, height);
        int inset = ui.dp(4), size = ui.dp(36);
        int viewport = Math.max(0, (vertical ? height : width) - 2*inset - 2*size);
        for (int i = 0; i < cells.getChildCount(); i++) {
            View cell = cells.getChildAt(i);
            ViewGroup.LayoutParams p = cell.getLayoutParams();
            int target = Math.min(ui.dp(cell == active ? 162 : 124), viewport);
            if ((vertical ? p.height : p.width) != target) {
                if (vertical) p.height = target;
                else p.width = target;
                cell.forceLayout();
                cells.forceLayout();
                scroll.forceLayout();
            }
        }
        place(home, inset, size, width, height);
        place(scroll, inset+size, viewport, width, height);
        place(add, inset+size+viewport, size, width, height);
    }

    private void place(View child, int start, int size, int width, int height) {
        LayoutParams p = (LayoutParams)child.getLayoutParams();
        int inset = ui.dp(4);
        p.leftMargin = vertical ? inset : start;
        p.topMargin = vertical ? start : inset;
        p.gravity = Gravity.TOP | Gravity.LEFT;
        int w = vertical ? Math.max(0,width-2*inset) : size;
        int h = vertical ? size : Math.max(0,height-2*inset);
        if (child == scroll && (child.getMeasuredWidth() != w || child.getMeasuredHeight() != h))
            reveal = true;
        child.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!reveal || active == null) return;
        reveal = false;
        if (vertical) scroll.scrollTo(0, BoardTabs.reveal(active.getTop(), active.getBottom(),
            scroll.getHeight(), scroll.getScrollY()));
        else scroll.scrollTo(BoardTabs.reveal(active.getLeft(), active.getRight(),
            scroll.getWidth(), scroll.getScrollX()), 0);
    }
}
