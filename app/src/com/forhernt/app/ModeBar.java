package com.forhernt.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The lower bar of RustDesk's remote control: Touch or Mouse input as two modes, the keyboard and
 * the menu, in a compact translucent pill over the desktop. The chosen input mode stays lit, and
 * the bar steps aside for the keyboards, the menu and an external display, as KeyRow does.
 */
final class ModeBar extends LinearLayout {
    private final PanelView panel;
    private final TextView touchButton, mouseButton;
    private final ImageView keyboardButton, menuButton;
    private int ink, look;

    ModeBar(Context ctx, PanelView panel, Runnable modeAction, Runnable keyboardAction, Runnable menuAction) {
        super(ctx);
        this.panel = panel;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        setFocusable(false);
        setFocusableInTouchMode(false);
        setClickable(true);

        touchButton = textButton(ctx, R.string.mode_touch, v -> {
            if (panel.mouseMode()) modeAction.run();
        });
        mouseButton = textButton(ctx, R.string.bar_mouse, v -> {
            if (!panel.mouseMode()) modeAction.run();
        });
        addView(touchButton, new LayoutParams(-2, dp(40)));
        addView(mouseButton, new LayoutParams(-2, dp(40)));
        keyboardButton = iconButton(ctx, R.drawable.ic_menu_keyboard, R.string.bar_keyboard, keyboardAction);
        addView(keyboardButton, new LayoutParams(dp(40), dp(40)));
        menuButton = iconButton(ctx, R.drawable.ic_menu_more, R.string.bar_handle, menuAction);
        addView(menuButton, new LayoutParams(dp(40), dp(40)));

        color();
        refresh();
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private int dp(int v) {
        return dp(getContext(), v);
    }

    private TextView textButton(Context ctx, int label, OnClickListener click) {
        TextView t = new TextView(ctx);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setMinWidth(dp(ctx, 58));
        t.setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0);
        t.setFocusable(false);
        t.setFocusableInTouchMode(false);
        t.setClickable(true);
        t.setOnClickListener(click);
        return t;
    }

    private ImageView iconButton(Context ctx, int icon, int description, Runnable action) {
        ImageView v = new ImageView(ctx);
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 10));
        v.setFocusable(false);
        v.setFocusableInTouchMode(false);
        v.setClickable(true);
        v.setContentDescription(ctx.getString(description));
        v.setOnClickListener(view -> action.run());
        return v;
    }

    /** Shows the controls that are on, as the master switches say. */
    void setControls(boolean keyboard, boolean mouse) {
        touchButton.setVisibility(mouse ? VISIBLE : GONE);
        mouseButton.setVisibility(mouse ? VISIBLE : GONE);
        keyboardButton.setVisibility(keyboard ? VISIBLE : GONE);
        refresh();
    }

    /** Paints the chosen input mode. */
    void refresh() {
        boolean mouse = panel != null && panel.mouseMode();
        paint(touchButton, !mouse, 22);
        paint(mouseButton, mouse, 22);
    }

    /** A touch on the pill, even between its buttons, is not a touch on the desktop. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        return true;
    }

    /** In the colours of now. */
    void color() {
        Context ctx = getContext();
        int keys = ctx.getColor(R.color.keys) & 0x00FFFFFF;
        GradientDrawable back = new GradientDrawable();
        back.setColor(keys | 0xE6000000);
        back.setCornerRadius(dp(ctx, 24));
        back.setStroke(dp(ctx, 1), ctx.getColor(R.color.dock_line));
        setBackground(back);
        ink = ctx.getColor(R.color.ink);
        look++;
        touchButton.setText(R.string.mode_touch);
        mouseButton.setText(R.string.bar_mouse);
        touchButton.setContentDescription(ctx.getString(R.string.mode_touch));
        mouseButton.setContentDescription(ctx.getString(R.string.bar_mouse));
        keyboardButton.setContentDescription(ctx.getString(R.string.bar_keyboard));
        menuButton.setContentDescription(ctx.getString(R.string.bar_handle));
        keyboardButton.setBackground(pillBackground(false, 20));
        menuButton.setBackground(pillBackground(false, 20));
        ColorStateList tint = ColorStateList.valueOf(ink);
        keyboardButton.setImageTintList(tint);
        menuButton.setImageTintList(tint);
        refresh();
    }

    private void paint(TextView t, boolean on, int radiusDp) {
        Object seen = t.getTag();
        if (t.isSelected() == on && seen instanceof Integer && (Integer) seen == look) return;
        t.setSelected(on);
        Context ctx = getContext();
        t.setTextColor(on ? ctx.getColor(R.color.on_accent) : ink);
        t.setBackground(pillBackground(on, radiusDp));
        t.setTag(look);
    }

    private Drawable pillBackground(boolean on, int radiusDp) {
        Context ctx = getContext();
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(on ? ctx.getColor(R.color.accent) : Color.TRANSPARENT);
        shape.setCornerRadius(dp(ctx, radiusDp));
        int rgb = (on ? ctx.getColor(R.color.on_accent) : ink) & 0x00FFFFFF;
        return new RippleDrawable(ColorStateList.valueOf(rgb | 0x40000000), shape, new ColorDrawable(Color.WHITE));
    }
}
