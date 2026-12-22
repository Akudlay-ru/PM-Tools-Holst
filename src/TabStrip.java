package ru.pmtools.holsttablet;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Collections;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Pinned actions surround a scrollable row or column of open boards. */
final class TabStrip extends FrameLayout {
    private final TabletUi ui;
    private final View home, add;
    private final IntConsumer select, close;
    private final LinearLayout cells;
    private final FrameLayout stage;
    private FrameLayout scroll;
    private View active;
    private int edge = -1, alignment;
    private boolean vertical, reveal;
    private Runnable swipe;
    private float downX, downY;
    private boolean tracking;

    TabStrip(TabletUi ui, FrameLayout stage, Runnable list, Runnable create,
            IntConsumer select, IntConsumer close) {
        super(ui);
        this.ui = ui;
        this.stage = stage;
        this.select = select;
        this.close = close;
        setBackgroundColor(0xfffafbfd);
        setVisibility(GONE);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        home = tool(true, "Мои доски", list);
        add = tool(false, "Новая ссылка", create);
        addView(home);
        addView(add);
        cells = ui.line(false);
        cells.setDividerDrawable(new ColorDrawable(0xffdce2ed) {
            @Override public int getIntrinsicWidth() { return ui.dp(1); }
            @Override public int getIntrinsicHeight() { return ui.dp(1); }
        });
        cells.setShowDividers(LinearLayout.SHOW_DIVIDER_BEGINNING |
            LinearLayout.SHOW_DIVIDER_MIDDLE | LinearLayout.SHOW_DIVIDER_END);
        ui.root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l != or-ol || b-t != ob-ot) {
                resize();
                v.requestApplyInsets();
            }
        });
    }

    private View tool(boolean house, String name, Runnable click) {
        View v = new View(ui) {
            final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                c.translate(getWidth()/2f, getHeight()/2f);
                c.scale(ui.dp(20)/20f, ui.dp(20)/20f);
                pen.setStyle(Paint.Style.STROKE);
                pen.setColor(TabletUi.MUTED);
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
        boolean visible = enabled && tabs.size() > 0;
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
        setVisibility(visible ? VISIBLE : GONE);
        cells.removeAllViews();
        active = null;
        if (visible) {
            for (int t = 0; t < tabs.size(); t++) {
                int i = tabs.index(t);
                addTab(i, boards.items.get(i).name, i == boards.selected);
            }
        }
        resize();
        reveal = true;
        requestLayout();
        ui.root.requestApplyInsets();
    }

    private void addTab(int index, String title, boolean selected) {
        LinearLayout cell = ui.line(false);
        cell.setBackgroundColor(selected ? TabletUi.SOFT : Color.TRANSPARENT);
        TextView name = ui.label(title, 14, selected ? TabletUi.BLUE : TabletUi.MUTED, selected);
        name.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        name.setMaxLines(vertical ? 2 : 1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(ui.dp(12), 0, selected ? 0 : ui.dp(12), 0);
        name.setSelected(selected);
        name.setTooltipText(title);
        name.setContentDescription(title + (selected ? ", текущая вкладка" : ", вкладка"));
        ui.action(name, Color.TRANSPARENT, () -> select.accept(index));
        cell.addView(name, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        if (selected) {
            active = cell;
            View x = ui.icon("close", "Закрыть вкладку " + title, () -> close.accept(index));
            x.setBackgroundColor(Color.TRANSPARENT);
            x.setTooltipText("Закрыть вкладку");
            cell.addView(x, ui.dp(40), ui.dp(44));
        }
        cells.addView(cell, vertical ? MATCH_PARENT : ui.dp(selected ? 168 : 136),
            vertical ? ui.dp(56) : MATCH_PARENT);
    }

    boolean atTop() { return getVisibility() == VISIBLE && edge == BoardTabs.TOP; }

    // Keep controls clear of the actual camera and caption buttons, without
    // padding the entire canvas. All rectangles are in window coordinates.
    void avoidObstructions(WindowInsets insets, boolean merge, Insets outer) {
        if (getVisibility() != VISIBLE) return;
        int w = ui.root.getWidth(), h = ui.root.getHeight();
        if (w == 0 || h == 0) return;
        Rect band = new Rect(outer.left, outer.top, w - outer.right, h - outer.bottom);
        if (vertical) {
            if (edge == BoardTabs.LEFT) band.right = band.left + getLayoutParams().width;
            else band.left = band.right - getLayoutParams().width;
        } else {
            if (edge == BoardTabs.TOP) band.bottom = band.top + getLayoutParams().height;
            else band.top = band.bottom - getLayoutParams().height;
        }
        int length = vertical ? band.height() : band.width();
        BoardTabs.Span span = new BoardTabs.Span(length, alignment);
        if (insets.getDisplayCutout() != null)
            for (Rect r : insets.getDisplayCutout().getBoundingRects()) avoid(band, span, r);
        if (Build.VERSION.SDK_INT >= 35 && merge)
            for (Rect r : insets.getBoundingRects(WindowInsets.Type.captionBar()))
                if (r.width() < w) avoid(band, span, r);
        if (span.end - span.start < ui.dp(120)) span = new BoardTabs.Span(length, alignment);
        if (vertical) setPadding(0, span.start, 0, length - span.end);
        else setPadding(span.start, 0, length - span.end, 0);
    }

    private void avoid(Rect band, BoardTabs.Span span, Rect r) {
        if (!Rect.intersects(band, r)) return;
        int start = vertical ? r.top - band.top : r.left - band.left;
        int end = vertical ? r.bottom - band.top : r.right - band.left;
        span.exclude(start - ui.dp(4), end + ui.dp(4));
    }

    private void resize() {
        if (edge < 0) return;
        int width = ui.root.getWidth();
        int size = vertical ? Math.max(ui.dp(96), Math.min(ui.dp(148), width / 4)) : ui.dp(48);
        int side = edge == BoardTabs.LEFT ? Gravity.LEFT : edge == BoardTabs.RIGHT ? Gravity.RIGHT
            : edge == BoardTabs.BOTTOM ? Gravity.BOTTOM : Gravity.TOP;
        setLayoutParams(new LayoutParams(vertical ? size : MATCH_PARENT, vertical ? MATCH_PARENT : size, side));
        int gap = getVisibility() == VISIBLE ? size : 0;
        LayoutParams board = (LayoutParams)stage.getLayoutParams();
        board.setMargins(edge == BoardTabs.LEFT ? gap : 0, edge == BoardTabs.TOP ? gap : 0,
            edge == BoardTabs.RIGHT ? gap : 0, edge == BoardTabs.BOTTOM ? gap : 0);
        stage.setLayoutParams(board);
        updateEdge();
        reveal = true;
    }

    void setSwipe(Runnable action) {
        swipe = action;
        updateEdge();
    }

    private Rect gestureArea() {
        int mid = getHeight()/2;
        return new Rect(0, Math.max(0, mid-ui.dp(94)), ui.dp(22), Math.min(getHeight(), mid+ui.dp(94)));
    }

    private void updateEdge() {
        if (Build.VERSION.SDK_INT >= 29) {
            boolean enabled = edge == BoardTabs.LEFT && swipe != null && isShown();
            setSystemGestureExclusionRects(enabled ? Collections.singletonList(gestureArea())
                : Collections.emptyList());
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateEdge();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            tracking = edge == BoardTabs.LEFT && swipe != null &&
                gestureArea().contains((int)downX, (int)downY);
        }
        if (!tracking) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP) {
            float dx = event.getX()-downX, dy = Math.abs(event.getY()-downY);
            tracking = false;
            if (swipe != null && dx > ui.dp(40) && dx > 1.4f*dy) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                swipe.run();
                return true;
            }
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            tracking = false;
        }
        return super.dispatchTouchEvent(event) || tracking;
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w), height = MeasureSpec.getSize(h);
        setMeasuredDimension(width, height);
        int length = Math.max(0, vertical ? height - getPaddingTop() - getPaddingBottom()
            : width - getPaddingLeft() - getPaddingRight());
        int size = Math.min(ui.dp(48), length / 4);
        int content = (cells.getChildCount()+1)*ui.dp(1);
        for (int i = 0; i < cells.getChildCount(); i++) {
            View cell = cells.getChildAt(i);
            ViewGroup.LayoutParams p = cell.getLayoutParams();
            if (!vertical) {
                int wanted = ui.dp(cell == active ? 168 : 136);
                int limit = Math.max(ui.dp(88), length - 2*size - 2*ui.dp(1));
                if (p.width != Math.min(wanted, limit)) {
                    p.width = Math.min(wanted, limit);
                    cell.forceLayout();
                    cells.forceLayout();
                    scroll.forceLayout();
                }
            }
            content += vertical ? p.height : p.width;
        }
        int viewport = Math.min(length - 2*size, content);
        int start = BoardTabs.offset(length, viewport + 2*size, alignment);
        place(home, start, size, width, height);
        place(scroll, start + size, viewport, width, height);
        place(add, start + size + viewport, size, width, height);
    }

    private void place(View child, int start, int size, int width, int height) {
        LayoutParams p = (LayoutParams)child.getLayoutParams();
        p.leftMargin = vertical ? 0 : start;
        p.topMargin = vertical ? start : 0;
        p.gravity = Gravity.TOP | Gravity.LEFT;
        int w = vertical ? width : size;
        int h = vertical ? size : height;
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
