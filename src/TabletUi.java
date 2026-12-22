package ru.pmtools.holsttablet;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

abstract class TabletUi extends Activity {
    static final int INK = 0xff162b4b, BLUE = 0xff215bd6, SOFT = 0xffeaf1ff;
    static final int MUTED = 0xff56667b, RED = 0xffb32a34, PALE = 0xfff2f5fa;
    static final int WHITE = Color.WHITE;
    FrameLayout root, overlay;
    LinearLayout sheet;

    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    GradientDrawable box(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    LinearLayout line(boolean vertical) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(top);
        parent.addView(child, lp);
    }

    void flex(LinearLayout parent, View child) {
        parent.addView(child, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    }

    TextView label(String name, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    void action(View v, int color, Runnable task) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28275ebf), box(color, 14), null));
        v.setOnClickListener(clicked -> task.run());
        v.setFocusable(true);
    }

    TextView button(String title, int bg, int fg, Runnable task) {
        TextView b = label(title, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(50));
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        action(b, bg, task);
        return b;
    }

    View icon(String kind, String description, Runnable task) {
        View v = new View(this) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                c.scale(getWidth()/48f, getHeight()/48f);
                p.setColor(MUTED);
                p.setStrokeWidth(2);
                p.setStrokeCap(Paint.Cap.ROUND);
                if (kind.equals("close")) {
                    c.drawLine(17, 17, 31, 31, p);
                    c.drawLine(31, 17, 17, 31, p);
                } else {
                    c.rotate(45, 24, 24);
                    p.setStyle(Paint.Style.STROKE);
                    c.drawRoundRect(21, 14, 27, 30, 1, 1, p);
                    c.drawLine(21, 18, 27, 18, p);
                    c.drawLine(21, 30, 24, 34, p);
                    c.drawLine(27, 30, 24, 34, p);
                }
            }
        };
        v.setContentDescription(description);
        action(v, kind.equals("close") ? PALE : Color.TRANSPARENT, task);
        return v;
    }

    // Abstract local marks. No screenshots of project data are stored on disk.
    View swatch(int index) {
        return new View(this) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final int[] colors = {0xff245eda, 0xff007e72, 0xffb65626, 0xff7954bb};
            @Override protected void onDraw(Canvas c) {
                c.scale(getWidth()/48f, getHeight()/48f);
                p.setColor(colors[index % colors.length]);
                c.drawRoundRect(0,0,48,48,12,12,p);
                p.setColor(WHITE);
                switch (index % 4) {
                    case 0:
                        c.drawRoundRect(10,11,23,37,2,2,p);
                        c.drawRoundRect(26,11,38,21,2,2,p);
                        p.setAlpha(145);
                        c.drawRoundRect(26,24,38,37,2,2,p);
                        break;
                    case 1:
                        c.rotate(-14,24,24);
                        p.setAlpha(150);
                        c.drawRoundRect(11,10,31,31,3,3,p);
                        c.rotate(23,24,24);
                        p.setAlpha(255);
                        c.drawRoundRect(17,16,37,37,3,3,p);
                        break;
                    case 2:
                        for (int j=0; j<3; j++) {
                            p.setAlpha(145+55*j);
                            c.drawRoundRect(11+j*10,24-j*7,17+j*10,36,2,2,p);
                        }
                        break;
                    default:
                        c.rotate(45,24,24);
                        for (int j=0; j<4; j++) {
                            p.setAlpha(j == 1 ? 145 : 255);
                            c.drawRoundRect(12,12,22,22,2,2,p);
                            c.rotate(90,24,24);
                        }
                }
            }
        };
    }

    void choices(String[] labels, int selected, IntConsumer changed, String... pictures) {
        add(sheet, choiceRow(labels, selected, changed, pictures), 10);
    }

    LinearLayout choiceRow(String[] labels, int selected, IntConsumer changed, String... pictures) {
        LinearLayout row = line(false);
        row.setBackground(box(PALE, 15));
        row.setPadding(dp(3),dp(3),dp(3),dp(3));
        for (int i=0; i<labels.length; i++) {
            final int index = i;
            TextView control = button(labels[i], i == selected ? BLUE : PALE,
                i == selected ? WHITE : INK, () -> {
                    if (row.getChildAt(index).isSelected()) return;
                    for (int j=0; j<row.getChildCount(); j++) {
                        TextView option = (TextView) row.getChildAt(j);
                        option.setSelected(index == j);
                        option.setBackground(box(index == j ? BLUE : PALE, 13));
                        option.setTextColor(index == j ? WHITE : INK);
                    }
                    changed.accept(index);
                });
            control.setSelected(i == selected);
            control.setTextSize(15);
            control.setPadding(dp(3), dp(6), dp(3), dp(6));
            if (i < pictures.length) {
                int id = getResources().getIdentifier(pictures[i], "mipmap", getPackageName());
                if (id != 0) {
                    android.graphics.drawable.Drawable icon = getDrawable(id);
                    icon.setBounds(0, 0, dp(50), dp(50));
                    control.setCompoundDrawables(null, icon, null, null);
                    control.setCompoundDrawablePadding(dp(4));
                }
            }
            flex(row, control);
        }
        return row;
    }

    void toggle(String title, boolean enabled, Consumer<Boolean> change) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(16);
        s.setTextColor(INK);
        s.setMinHeight(dp(50));
        s.setPadding(dp(6),0,dp(6),0);
        s.setSwitchPadding(dp(12));
        s.setChecked(enabled);
        s.setOnCheckedChangeListener((v, checked) -> change.accept(checked));
        add(sheet, s, 2);
    }

    // Inline sections share the same sheet and Back action. Keep the original
    // sheet for asynchronous cache updates and bookmark actions.
    void section(String title, boolean expanded, Runnable content) {
        LinearLayout owner = sheet;
        TextView header = label("", 17, INK, true);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12),0,dp(12),0);
        header.setMinHeight(dp(46));
        add(owner, header, 8);
        int start = owner.getChildCount();
        content.run();
        int end = owner.getChildCount();
        Consumer<Boolean> display = open -> {
            header.setText((open ? "▾   " : "▸   ") + title);
            header.setContentDescription(title + (open ? ", свернуть" : ", раскрыть"));
            header.setSelected(open);
            for (int i = start; i < end; i++) owner.getChildAt(i).setVisibility(open ? View.VISIBLE : View.GONE);
        };
        action(header, PALE, () -> display.accept(!header.isSelected()));
        display.accept(expanded);
    }

    void slider(String title, int max, int initial, IntFunction<String> format, IntConsumer use) {
        LinearLayout row = line(false);
        flex(row, label(title, 16, INK, true));
        TextView value = label(format.apply(initial), 16, BLUE, true);
        row.addView(value);
        add(sheet, row, 16);
        SeekBar slider = new SeekBar(this);
        slider.setMax(max);
        slider.setProgress(initial);
        slider.setMinimumHeight(dp(48));
        slider.setContentDescription(title + ", " + value.getText());
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean dragging;
            @Override public void onProgressChanged(SeekBar s, int progress, boolean user) {
                value.setText(format.apply(progress));
                s.setContentDescription(title + ", " + value.getText());
                if (user && !dragging) use.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                use.accept(s.getProgress());
            }
        });
        add(sheet, slider, 0);
    }

    void row(int i, String title, String detail, boolean active, Runnable select, Runnable edit) {
        LinearLayout item = line(false);
        item.setBackground(box(active ? SOFT : WHITE, 14));
        LinearLayout area = line(false);
        area.setPadding(dp(10), dp(10), 0, dp(10));
        area.addView(swatch(i), dp(44), dp(44));
        TextView name = label(title, 17, active ? BLUE : INK, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout info = line(true);
        info.setPadding(dp(13), 0, dp(4), 0);
        add(info, name, 0);
        if (!detail.isEmpty()) add(info, label(detail, 13, MUTED, false), 1);
        flex(area, info);
        if (active) area.addView(label("✓", 19, BLUE, true));
        area.setContentDescription(title + (active ? ", открыта" : "") + " " + detail);
        action(area, Color.TRANSPARENT, select);
        flex(item, area);
        if (edit != null) item.addView(icon("edit", "Изменить " + title, edit), dp(48), dp(48));
        add(sheet, item, 5);
    }

    void panel(String title, Runnable dismiss) {
        overlay.removeAllViews();
        overlay.setVisibility(View.VISIBLE);
        overlay.setOnClickListener(v -> dismiss.run());
        ScrollView card = new ScrollView(this) {
            @Override protected void onMeasure(int width, int height) {
                int w = Math.min(MeasureSpec.getSize(width), dp(524));
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), height);
            }
        };
        card.setBackground(box(WHITE, 26));
        card.setClipToOutline(true);
        card.setElevation(dp(8));
        card.setClickable(true);
        sheet = line(true);
        sheet.setClickable(true);
        sheet.setPadding(dp(20),dp(18),dp(20),dp(20));
        LinearLayout head = line(false);
        TextView h = label(title, 26, INK, true);
        h.setPadding(dp(6),0,0,0);
        flex(head, h);
        head.addView(icon("close", "Закрыть", dismiss), dp(48), dp(48));
        add(sheet, head, 0);
        card.addView(sheet, MATCH_PARENT, WRAP_CONTENT);
        overlay.addView(card, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(125).start();
    }

    EditText field(String caption, String value, boolean link) {
        add(sheet, label(caption, 14, MUTED, true), 16);
        EditText f = new EditText(this);
        f.setBackground(box(PALE, 12));
        f.setTextSize(17);
        f.setTextColor(INK);
        f.setHintTextColor(MUTED);
        f.setPadding(dp(14), dp(13), dp(14), dp(13));
        f.setInputType(InputType.TYPE_CLASS_TEXT | (link
            ? InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            : InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
        f.setMaxLines(link ? 4 : 1);
        f.setFilters(new InputFilter[] { new InputFilter.LengthFilter(link ? 8192 : 100) });
        f.setHint(link ? "https://app.holst.so/…" : "Название доски");
        f.setContentDescription(caption);
        f.setText(value);
        f.setSelectAllOnFocus(true);
        f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        add(sheet, f, 6);
        return f;
    }
}
