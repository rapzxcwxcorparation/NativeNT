package com.forhernt.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The keys of a PC that Android's keyboard has not, in a bar above it like RustDesk's. Ctrl, Alt, Shift and Win wait
 * for the next key; Fn swaps the extra keys for F1 to F12; ... shows or hides them; the pin keeps the bar while the
 * keyboard is down. The keys wrap onto more lines as the screen needs.
 */
final class KeyRow extends LinearLayout {
    private static final int COPY = -103, PASTE = -104, SAVE = -105;
    private static final int CTRL = -PanelView.CTRL, ALT = -PanelView.ALT, SHIFT = -PanelView.SHIFT, WIN = -PanelView.WIN;
    private static final String[] EXTRA_NAMES = {"Esc", "Tab", "Home", "End", "Ins", "Del", "PgUp", "PgDn", "PrtScr",
        "ScrLk", "Pause", "Menu", "Enter", "\u2190", "\u2191", "\u2193", "\u2192", "^C", "^V", "^S"};
    private static final int[] EXTRA_KEYS = {0x1B, 0x09, 0x24, 0x23, 0x2D, 0x2E, 0x21, 0x22, 0x2C, 0x91, 0x13, 0x5D,
        0x0D, 0x25, 0x26, 0x28, 0x27, COPY, PASTE, SAVE};

    private final PanelView panel;
    private final FlowLayout flow;
    private final List<TextView> latchedButtons = new ArrayList<>();
    private final List<Integer> latchedMasks = new ArrayList<>();
    private final List<TextView> fnButtons = new ArrayList<>();
    private final List<TextView> extraButtons = new ArrayList<>();
    private final TextView fnButton, moreButton, pinButton;
    private final Runnable onHeight;
    private int ink;
    private boolean ime, pinned, fn, more = true;

    KeyRow(Context ctx, PanelView panel, Runnable onHeight) {
        super(ctx);
        this.panel = panel;
        this.onHeight = onHeight;
        setOrientation(VERTICAL);
        flow = new FlowLayout(ctx, dp(ctx, 4), dp(ctx, 4));
        flow.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 6));
        addView(flow, new LayoutParams(-1, -2));

        flow.addView(textButton(ctx, "Ctrl", CTRL, false));
        flow.addView(textButton(ctx, "Alt", ALT, false));
        flow.addView(textButton(ctx, "Shift", SHIFT, false));
        flow.addView(textButton(ctx, "Win", WIN, true));

        fnButton = modeButton(ctx, "Fn", R.string.key_bar_fn, v -> {
            fn = !fn;
            if (fn) more = false;
            refreshRows();
        });
        flow.addView(fnButton);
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
        flow.addView(pinButton);
        moreButton = modeButton(ctx, "...", R.string.key_bar_more, v -> {
            more = !more;
            if (more) fn = false;
            refreshRows();
        });
        flow.addView(moreButton);

        for (int i = 1; i <= 12; i++) {
            TextView key = textButton(ctx, "F" + i, 0x6F + i, false);
            key.setVisibility(GONE);
            fnButtons.add(key);
            flow.addView(key);
        }
        for (int i = 0; i < EXTRA_KEYS.length; i++) {
            TextView key = textButton(ctx, EXTRA_NAMES[i], EXTRA_KEYS[i], false);
            extraButtons.add(key);
            flow.addView(key);
        }

        panel.onLatched(this::showLatched);
        color();
        refreshRows();
        refreshVisibility();
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static void style(TextView t, Context ctx) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setMinWidth(dp(ctx, 44));
        t.setMinHeight(dp(ctx, 44));
        t.setPadding(dp(ctx, 10), 0, dp(ctx, 10), 0);
        t.setFocusable(false);
        t.setFocusableInTouchMode(false);
        t.setClickable(true);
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
            if (key == WIN && (panel.latched() & PanelView.WIN) != 0) {
                panel.latch(PanelView.WIN);
                panel.press(0x5B);
            } else if (key == COPY) panel.combo(0x11, 0x43);
            else if (key == PASTE) panel.combo(0x11, 0x56);
            else if (key == SAVE) panel.combo(0x11, 0x53);
            else if (key < 0) panel.latch(-key);
            else panel.press(key);
        });
        if (key < 0) {
            latchedButtons.add(t);
            latchedMasks.add(-key);
        }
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

    /** Shows the extra keys, F1 to F12, or neither, and paints what is on. */
    private void refreshRows() {
        for (TextView t : fnButtons) t.setVisibility(fn ? VISIBLE : GONE);
        for (TextView t : extraButtons) t.setVisibility(more ? VISIBLE : GONE);
        flow.requestLayout();
        showLatched();
        if (onHeight != null) onHeight.run();
    }

    /** The Android keyboard went up or down: the bar follows it unless pinned. */
    void setKeyboard(int height, int clearBottom) {
        ime = height > 0;
        setTranslationY(-(ime ? height + clearBottom : clearBottom));
        refreshVisibility();
    }

    /** Hides the bar and lets go of the pin: keyboard controls are off or reset. */
    void off() {
        ime = false;
        pinned = false;
        refreshVisibility();
    }

    private void refreshVisibility() {
        boolean on = ime || pinned;
        setVisibility(on ? VISIBLE : GONE);
        if (!on) panel.clearLatch();
        showLatched();
    }

    /** The room above Android's keyboard that the bar takes, so the desktop fits over it. */
    int neededHeight() {
        if (getVisibility() != VISIBLE) return 0;
        int w = panel.getWidth();
        if (w <= 0) return dp(getContext(), 48);
        flow.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return flow.getMeasuredHeight();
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
        setBackgroundColor(ctx.getColor(R.color.keys));
        ink = ctx.getColor(R.color.ink);
        for (int i = 0; i < flow.getChildCount(); i++) {
            View v = flow.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            ((TextView) v).setTextColor(ink);
            v.setBackgroundColor(0);
        }
        showLatched();
    }

    private void showLatched() {
        Context ctx = getContext();
        for (int i = 0; i < latchedButtons.size(); i++) {
            boolean on = (panel.latched() & latchedMasks.get(i)) != 0;
            latchedButtons.get(i).setBackgroundColor(on ? ctx.getColor(R.color.accent) : 0);
            latchedButtons.get(i).setTextColor(on ? ctx.getColor(R.color.on_accent) : ink);
        }
        paintMode(fnButton, fn);
        paintMode(moreButton, more);
        paintMode(pinButton, pinned);
    }

    private void paintMode(TextView t, boolean on) {
        Context ctx = getContext();
        t.setBackgroundColor(on ? ctx.getColor(R.color.accent) : 0);
        t.setTextColor(on ? ctx.getColor(R.color.on_accent) : ink);
    }

    /** Buttons in order, wrapping onto another line when the screen is too narrow. */
    static final class FlowLayout extends ViewGroup {
        private final int hSpace, vSpace;

        FlowLayout(Context ctx, int hSpace, int vSpace) {
            super(ctx);
            this.hSpace = hSpace;
            this.vSpace = vSpace;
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
