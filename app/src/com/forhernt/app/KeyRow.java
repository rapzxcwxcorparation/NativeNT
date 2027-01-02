package com.forhernt.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The keys of a PC that Android's keyboard has not, in a compact translucent bar above it like RustDesk's.
 * Ctrl, Alt, Shift and Win stay held until tapped again; Fn swaps the extra keys for F1 to F12; ... opens and
 * closes the extra keys; the pin keeps the bar while the keyboard is down. Keys wrap as the screen needs.
 */
final class KeyRow extends LinearLayout {
    private static final int COPY = -103, PASTE = -104, SAVE = -105;
    private static final int CTRL = -PanelView.CTRL, ALT = -PanelView.ALT, SHIFT = -PanelView.SHIFT, WIN = -PanelView.WIN;
    private static final String[] MORE_TOP_NAMES = {"Esc", "Tab", "Home", "End", "Ins", "Del", "PgUp", "PgDn",
        "PrtScr", "ScrLk", "Pause", "Menu", "Enter"};
    private static final int[] MORE_TOP_KEYS = {0x1B, 0x09, 0x24, 0x23, 0x2D, 0x2E, 0x21, 0x22, 0x2C, 0x91, 0x13, 0x5D, 0x0D};
    private static final String[] MORE_BOTTOM_NAMES = {"\u2190", "\u2191", "\u2193", "\u2192", "Ctrl+C", "Ctrl+V", "Ctrl+S"};
    private static final int[] MORE_BOTTOM_KEYS = {0x25, 0x26, 0x28, 0x27, COPY, PASTE, SAVE};

    private final PanelView panel;
    private final FlowLayout topRow, fnRow, moreTop, moreBottom;
    private final List<TextView> modifierButtons = new ArrayList<>();
    private final List<Integer> modifierMasks = new ArrayList<>();
    private final TextView fnButton, pinButton, moreButton;
    private int ink, look;
    private boolean ime, soft, menu, pinned, fn, more;
    private Runnable shownChanged = () -> { };

    KeyRow(Context ctx, PanelView panel) {
        super(ctx);
        this.panel = panel;
        setFocusable(false);
        setFocusableInTouchMode(false);
        setOrientation(VERTICAL);
        setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 6));
        topRow = row(ctx);
        fnRow = row(ctx);
        moreTop = row(ctx);
        moreBottom = row(ctx);

        modifier(ctx, topRow, "Ctrl", CTRL, false);
        modifier(ctx, topRow, "Alt", ALT, false);
        modifier(ctx, topRow, "Shift", SHIFT, false);
        modifier(ctx, topRow, "Win", WIN, true);

        fnButton = modeButton(ctx, "Fn", R.string.key_bar_fn, v -> {
            fn = !fn;
            if (fn) more = false;
            refreshRows();
        });
        topRow.addView(fnButton);
        pinButton = new TextView(ctx) {
            @Override protected void onDraw(Canvas canvas) {
                drawPin(this, canvas);
            }
        };
        style(pinButton, ctx);
        pinButton.setText("");
        pinButton.setContentDescription(ctx.getString(R.string.key_bar_pin));
        pinButton.setOnClickListener(v -> {
            pinned = !pinned;
            refreshVisibility();
        });
        topRow.addView(pinButton);
        moreButton = modeButton(ctx, "...", R.string.key_bar_more, v -> {
            more = !more;
            if (more) fn = false;
            refreshRows();
        });
        topRow.addView(moreButton);

        for (int i = 1; i <= 12; i++) fnRow.addView(textButton(ctx, "F" + i, 0x6F + i, false));
        for (int i = 0; i < MORE_TOP_KEYS.length; i++) moreTop.addView(textButton(ctx, MORE_TOP_NAMES[i], MORE_TOP_KEYS[i], false));
        for (int i = 0; i < MORE_BOTTOM_KEYS.length; i++) moreBottom.addView(textButton(ctx, MORE_BOTTOM_NAMES[i], MORE_BOTTOM_KEYS[i], false));

        panel.onLatched(this::stateChanged);
        color();
        refreshRows();
        refreshVisibility();
    }

    private FlowLayout row(Context ctx) {
        FlowLayout f = new FlowLayout(ctx, dp(ctx, 4), dp(ctx, 3));
        addView(f, new LayoutParams(-1, -2));
        return f;
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static void style(TextView t, Context ctx) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setMinWidth(dp(ctx, 34));
        t.setMinHeight(dp(ctx, 32));
        t.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8));
        t.setFocusable(false);
        t.setFocusableInTouchMode(false);
        t.setClickable(true);
    }

    private void modifier(Context ctx, FlowLayout row, String label, int key, boolean drawWin) {
        TextView t = drawWin ? new TextView(ctx) {
            @Override protected void onDraw(Canvas canvas) {
                drawWinKey(this, canvas);
            }
        } : new TextView(ctx);
        t.setText(label);
        style(t, ctx);
        int mask = -key;
        t.setOnClickListener(v -> panel.toggleSticky(mask));
        modifierButtons.add(t);
        modifierMasks.add(mask);
        row.addView(t);
    }

    private TextView textButton(Context ctx, String label, int key, boolean drawWin) {
        TextView t = drawWin ? new TextView(ctx) {
            @Override protected void onDraw(Canvas canvas) {
                drawWinKey(this, canvas);
            }
        } : new TextView(ctx);
        t.setText(label);
        style(t, ctx);
        t.setOnClickListener(v -> {
            if (key == COPY) panel.comboSticky(0x11, 0x43);
            else if (key == PASTE) panel.comboSticky(0x11, 0x56);
            else if (key == SAVE) panel.comboSticky(0x11, 0x53);
            else panel.pressSticky(key);
        });
        return t;
    }

    private TextView modeButton(Context ctx, String label, int description, View.OnClickListener click) {
        TextView t = new TextView(ctx);
        t.setText(label);
        style(t, ctx);
        t.setContentDescription(ctx.getString(description));
        t.setOnClickListener(click);
        return t;
    }

    /** Shows the extra keys on their own rows, F1 to F12, or neither, and paints what is on. */
    private void refreshRows() {
        fnRow.setVisibility(fn ? VISIBLE : GONE);
        moreTop.setVisibility(more ? VISIBLE : GONE);
        moreBottom.setVisibility(more ? VISIBLE : GONE);
        showLatched();
    }

    /** Whether the bar is on screen and so covers the bottom of the desktop. */
    boolean shown() {
        return getVisibility() == VISIBLE;
    }

    /** Called when the bar comes or goes, so that the buttons of the desktop can make room for it. */
    void onShownChanged(Runnable r) {
        shownChanged = r;
    }

    /** The Android keyboard went up or down: the bar follows it, a held modifier or the pin, unless the built-in keyboard is there. */
    void setKeyboard(int height, int clearBottom) {
        ime = height > 0;
        setTranslationY(-(ime ? height + clearBottom : clearBottom));
        refreshVisibility();
    }

    /** The built-in keyboard is open: it has its own keys, so this bar steps aside. */
    void setSoft(boolean on) {
        soft = on;
        refreshVisibility();
    }

    /** The side menu is open: it lies over the bottom of the desktop, so the bar steps aside while it is there. */
    void setMenu(boolean on) {
        menu = on;
        refreshVisibility();
    }

    /** Hides the bar and lets go of the pin and held modifiers: keyboard controls are off or reset. */
    void off() {
        ime = false;
        pinned = false;
        panel.clearSticky();
        refreshVisibility();
    }

    private void stateChanged() {
        refreshVisibility();
    }

    private void refreshVisibility() {
        boolean on = (ime || pinned || panel.sticky() != 0) && !soft && !menu;
        int want = on ? VISIBLE : GONE;
        boolean changed = getVisibility() != want;
        if (changed) setVisibility(want);
        showLatched();
        if (changed) shownChanged.run();
    }

    /** A touch on the bar, even between its keys, is not a touch on the desktop. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        return true;
    }

    static void drawWinKey(TextView key, Canvas canvas) {
        float cx = key.getWidth() / 2f, cy = key.getHeight() / 2f;
        float size = Math.min(7 * key.getResources().getDisplayMetrics().density, Math.min(cx, cy) * .66f);
        // A centered, single-line TextView can have a large negative scroll offset.
        cx += key.getScrollX();
        cy += key.getScrollY();
        float gap = Math.max(.5f, size / 10);
        Paint paint = key.getPaint();
        paint.setColor(key.getCurrentTextColor());
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(cx - size, cy - size, cx - gap, cy - gap, paint);
        canvas.drawRect(cx + gap, cy - size, cx + size, cy - gap, paint);
        canvas.drawRect(cx - size, cy + gap, cx - gap, cy + size, paint);
        canvas.drawRect(cx + gap, cy + gap, cx + size, cy + size, paint);
    }

    static void drawPin(TextView key, Canvas canvas) {
        float d = key.getResources().getDisplayMetrics().density;
        float cx = key.getWidth() / 2f + key.getScrollX();
        float cy = key.getHeight() / 2f + key.getScrollY();
        float s = Math.min(8 * d, Math.min(key.getWidth(), key.getHeight()) * .36f);
        Paint paint = key.getPaint();
        paint.setColor(key.getCurrentTextColor());
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(cx - s * .78f, cy - s, cx + s * .78f, cy - s * .2f, s * .35f, s * .35f, paint);
        Path body = new Path();
        body.moveTo(cx - s * .36f, cy - s * .25f);
        body.lineTo(cx + s * .36f, cy - s * .25f);
        body.lineTo(cx + s * .16f, cy + s * .3f);
        body.lineTo(cx - s * .16f, cy + s * .3f);
        body.close();
        canvas.drawPath(body, paint);
        paint.setStrokeWidth(Math.max(1f, s * .22f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(cx, cy + s * .3f, cx, cy + s, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** In the colours of now. */
    void color() {
        Context ctx = getContext();
        int keys = ctx.getColor(R.color.keys) & 0x00FFFFFF;
        setBackgroundColor(keys | 0xE6000000);  // translucent, so the desktop shows a little behind the bar
        ink = ctx.getColor(R.color.ink);
        look++;
        fnButton.setContentDescription(ctx.getString(R.string.key_bar_fn));
        pinButton.setContentDescription(ctx.getString(R.string.key_bar_pin));
        moreButton.setContentDescription(ctx.getString(R.string.key_bar_more));
        showLatched();
    }

    private void showLatched() {
        for (int i = 0; i < modifierButtons.size(); i++) {
            paint(modifierButtons.get(i), (panel.sticky() & modifierMasks.get(i)) != 0);
        }
        paint(fnButton, fn);
        paint(moreButton, more);
        paint(pinButton, pinned);
    }

    private void paint(TextView t, boolean on) {
        Object seen = t.getTag();
        if (t.isSelected() == on && seen instanceof Integer && (Integer) seen == look) return;
        t.setSelected(on);
        t.setTextColor(on ? getContext().getColor(R.color.on_accent) : ink);
        t.setBackground(keyBackground(on));
        t.setTag(look);
    }

    /** A translucent ripple for feedback, and the accent while the key is held or the mode is on. */
    private Drawable keyBackground(boolean on) {
        Context ctx = getContext();
        int base = on ? ctx.getColor(R.color.accent) : Color.TRANSPARENT;
        int rgb = on ? ctx.getColor(R.color.on_accent) : ink;
        int ripple = (rgb & 0x00FFFFFF) | 0x40000000;
        return new RippleDrawable(ColorStateList.valueOf(ripple), new ColorDrawable(base), new ColorDrawable(Color.WHITE));
    }

    /** Buttons in order, wrapping onto another line when the row is too narrow. */
    static final class FlowLayout extends ViewGroup {
        private final int hSpace, vSpace;

        FlowLayout(Context ctx, int hSpace, int vSpace) {
            super(ctx);
            this.hSpace = hSpace;
            this.vSpace = vSpace;
        }

        @Override protected ViewGroup.LayoutParams generateDefaultLayoutParams() {
            return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int maxWidth = widthMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE
                    : Math.max(0, widthSize - getPaddingLeft() - getPaddingRight());
            int lineW = 0, lineH = 0, totalH = 0, maxW = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int widthSpec = maxWidth == Integer.MAX_VALUE ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                        : MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST);
                child.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth(), ch = child.getMeasuredHeight();
                if (lineW > 0 && lineW + hSpace + cw > maxWidth) {
                    maxW = Math.max(maxW, lineW);
                    totalH += lineH + vSpace;
                    lineW = cw;
                    lineH = ch;
                } else {
                    lineW = lineW == 0 ? cw : lineW + hSpace + cw;
                    lineH = Math.max(lineH, ch);
                }
            }
            if (lineH > 0) {
                maxW = Math.max(maxW, lineW);
                totalH += lineH;
            }
            int w = maxW + getPaddingLeft() + getPaddingRight();
            int h = totalH + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = Math.max(0, r - l - getPaddingLeft() - getPaddingRight());
            int x = getPaddingLeft(), y = getPaddingTop(), lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth(), ch = child.getMeasuredHeight();
                if (x > getPaddingLeft() && x - getPaddingLeft() + cw > maxWidth) {
                    x = getPaddingLeft();
                    y += lineH + vSpace;
                    lineH = 0;
                }
                child.layout(x, y, x + cw, y + ch);
                x += cw + hSpace;
                lineH = Math.max(lineH, ch);
            }
        }
    }
}
