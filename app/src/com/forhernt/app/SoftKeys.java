package com.forhernt.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;

import java.util.ArrayList;

/**
 * The Windows keyboard on the phone's screen: the 75% layout of a PC in native code, no WebView.
 * Esc and F1 to F12, the number row, QWERTY and the modifiers with the arrow keys that a 75% board has.
 * It lies over the desktop, can be drawn up or down by its header, and has two modes: one piece, or
 * split in two halves for two thumbs (also upright). Modifiers latch for the next key when tapped and
 * are held while a finger stays on them; a latched Win key opens Start on a second tap. Keys repeat while held.
 */
final class SoftKeys extends View {
    private static final float SIZE_MIN = Controls.KEYBOARD_SIZE_MIN, SIZE_MAX = Controls.KEYBOARD_SIZE_MAX,
            SIZE_DEFAULT = Controls.KEYBOARD_SIZE_DEFAULT;

    private static final int NORMAL = 0, MOD = 1, WIN = 2, CAPS = 3, SPACE = 4, SPACE_R = 5;
    private static final int CHIP_NONE = 0, CHIP_MORE = 1, CHIP_VOICE = 2;
    private static final float TARGET_DP = 48f;
    private static final float LEFT_MIN = 0f, LEFT_MAX = 8.25f, RIGHT_MIN = 7.5f, RIGHT_MAX = 16f;
    private static final float SPACE_FULL = 5.25f;

    private static final class Key {
        final String label, shifted;
        final int vk, kind;
        final float x, y, w;
        final boolean special;

        Key(String label, String shifted, int vk, float x, float y, float w, int kind) {
            this.label = label;
            this.shifted = shifted != null ? shifted : label;
            this.vk = vk;
            this.x = x;
            this.y = y;
            this.w = w;
            this.kind = kind;
            boolean letter = kind == NORMAL && label.length() == 1 && !label.equals(" ") && !Character.isDigit(label.charAt(0));
            this.special = kind != NORMAL && kind != SPACE && kind != SPACE_R || kind == NORMAL && !letter && label.length() > 1;
        }
    }

    private static final ArrayList<Key> keys = new ArrayList<>();

    private static void key(String label, String shifted, int vk, float x, float y, float w, int kind) {
        keys.add(new Key(label, shifted, vk, x, y, w, kind));
    }

    static {
        int i;
        // Row 0: Esc, F1 to F12, PrtSc, Del.
        key("Esc", null, 0x1B, 0, 0, 1, NORMAL);
        for (i = 0; i < 6; i++) key("F" + (i + 1), null, 0x70 + i, 1.25f + i, 0, 1, NORMAL);
        for (i = 0; i < 6; i++) key("F" + (i + 7), null, 0x76 + i, 8 + i, 0, 1, NORMAL);
        key("PrtSc", null, 0x2C, 14, 0, 1, NORMAL);
        key("Del", null, 0x2E, 15, 0, 1, NORMAL);

        // Row 1: number row, Bksp, Home.
        key("`", "~", 0xC0, 0, 1, 1, NORMAL);
        String numbers = "1234567890";
        String symbols = "!@#$%^&*()";
        for (i = 0; i < 10; i++) key(String.valueOf(numbers.charAt(i)), String.valueOf(symbols.charAt(i)), 0x31 + i, 1 + i, 1, 1, NORMAL);
        key("-", "_", 0xBD, 11, 1, 1, NORMAL);
        key("=", "+", 0xBB, 12, 1, 1, NORMAL);
        key("Bksp", null, 0x08, 13, 1, 2, NORMAL);
        key("Home", null, 0x24, 15, 1, 1, NORMAL);

        // Row 2: Tab, QWERTY row, brackets, PgUp.
        key("Tab", null, 0x09, 0, 2, 1.5f, NORMAL);
        letters("QWERTYUIOP", 1.5f, 2);
        key("[", "{", 0xDB, 11.5f, 2, 1, NORMAL);
        key("]", "}", 0xDD, 12.5f, 2, 1, NORMAL);
        key("\\", "|", 0xDC, 13.5f, 2, 1.5f, NORMAL);
        key("PgUp", null, 0x21, 15, 2, 1, NORMAL);

        // Row 3: Caps, home row, Enter, PgDn.
        key("Caps", null, 0x14, 0, 3, 1.75f, CAPS);
        letters("ASDFGHJKL", 1.75f, 3);
        key(";", ":", 0xBA, 10.75f, 3, 1, NORMAL);
        key("'", "\"", 0xDE, 11.75f, 3, 1, NORMAL);
        key("Enter", null, 0x0D, 12.75f, 3, 2.25f, NORMAL);
        key("PgDn", null, 0x22, 15, 3, 1, NORMAL);

        // Row 4: Shift, ZXCV row, Shift, Up, End.
        key("Shift", null, 0xA0, 0, 4, 2.25f, MOD);
        letters("ZXCVBNM", 2.25f, 4);
        key(",", "<", 0xBC, 9.25f, 4, 1, NORMAL);
        key(".", ">", 0xBE, 10.25f, 4, 1, NORMAL);
        key("/", "?", 0xBF, 11.25f, 4, 1, NORMAL);
        key("Shift", null, 0xA1, 12.25f, 4, 1.75f, MOD);
        key("\u2191", null, 0x26, 14, 4, 1, NORMAL);
        key("End", null, 0x23, 15, 4, 1, NORMAL);

        // Row 5: Ctrl, Win, Alt, Space, Alt, Win, Menu, Ctrl, arrows.
        key("Ctrl", null, 0xA2, 0, 5, 1.25f, MOD);
        key("Win", null, 0x5B, 1.25f, 5, 1.25f, WIN);
        key("Alt", null, 0xA4, 2.5f, 5, 1.25f, MOD);
        key("", null, 0x20, 3.75f, 5, 4.25f, SPACE);
        key("", null, 0x20, 8, 5, 1, SPACE_R);
        key("Alt", null, 0xA5, 9, 5, 1, MOD);
        key("Win", null, 0x5C, 10, 5, 1, WIN);
        key("Menu", null, 0x5D, 11, 5, 1, NORMAL);
        key("Ctrl", null, 0xA3, 12, 5, 1, MOD);
        key("\u2190", null, 0x25, 13, 5, 1, NORMAL);
        key("\u2193", null, 0x28, 14, 5, 1, NORMAL);
        key("\u2192", null, 0x27, 15, 5, 1, NORMAL);
    }

    private static void letters(String row, float x, int y) {
        for (int i = 0; i < row.length(); i++) {
            String upper = String.valueOf(row.charAt(i));
            key(upper.toLowerCase(java.util.Locale.ROOT), upper, upper.charAt(0), x + i, y, 1, NORMAL);
        }
    }

    private static final int COUNT = keys.size();

    private final PanelActivity host;
    private final PanelView panel;
    private final Controls controls;
    private final float density;
    private final int touchSlop;
    private final boolean embedded;
    private final RectF win = new RectF(), header = new RectF(), moreRect = new RectF(), stopRect = new RectF();
    private final RectF[] cells = new RectF[COUNT];
    private final float[] fontPx = new float[COUNT];
    private final SparseArray<Press> presses = new SparseArray<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint measure = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF capRect = new RectF();
    private final Runnable repeat = this::repeatTick;

    private int windowColor, keyColor, specialColor, lineColor, ink, faint, downBg, downInk, latchedBg, latchedInk, paneColor;
    private float rowPx, unit;
    private float headerH, navBottom, topPad, boardW, boardH, freeW, freeH;
    private float sizeFrac, xFrac, yFrac, minSizeFrac;
    private float pillW, pillH, pillFont, paneTop;
    private boolean portrait, caps, collapsed, separate;
    private String pillLabel;
    private VoiceInput voice;
    private boolean voiceOn;
    private String voiceStatus = "";

    SoftKeys(PanelActivity host, PanelView panel) {
        this(host, panel, false);
    }

    SoftKeys(PanelActivity host, PanelView panel, boolean embedded) {
        super(host);
        this.host = host;
        this.panel = panel;
        this.embedded = embedded;
        controls = Controls.of(host);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(host).getScaledTouchSlop();
        separate = !embedded && controls.keyboardSeparate();
        loadPlacement();
        topPad = dpF(4);
        navBottom = dp(4);
        for (int i = 0; i < COUNT; i++) cells[i] = new RectF();
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextAlign(Paint.Align.CENTER);
        title.setTextSize(sp(11));
        setContentDescription(host.getString(R.string.soft_title));
        setVisibility(GONE);
        applyColors();
        if (embedded) {
            panel.onLatched(this::invalidate);
            return;
        }
        voice = new VoiceInput(host, panel, (on, status) -> {
            voiceOn = on;
            voiceStatus = status == null ? "" : status;
            layoutBoard();
            invalidate();
        });
        panel.onBuiltInKeyboard(this::openForTyping);
        panel.onLatched(this::invalidate);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) getLayoutParams();
            if (lp.width != r - l || lp.height != b - t || lp.leftMargin != l || lp.topMargin != t) {
                lp.width = r - l;
                lp.height = b - t;
                lp.leftMargin = l;
                lp.topMargin = t;
                setLayoutParams(lp);
            }
            boolean upright = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
            layoutBoard();
            invalidate();
            if (portrait == upright) return;
            portrait = upright;
            if (host instanceof MainActivity && controls.portraitSoftKeyboard() && portrait) {
                post(() -> {
                    if (portrait && host.keyboardControls() && !host.isExternalOutputActive() && isAttachedToWindow() && getVisibility() != VISIBLE) toggle();
                });
            }
        });
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    private float dpF(float v) {
        return v * density;
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float clampSize(float v) {
        return Math.max(SIZE_MIN, Math.min(SIZE_MAX, v));
    }

    private void loadPlacement() {
        collapsed = !embedded && !separate && controls.keyboardCollapsed();
        sizeFrac = clampSize(controls.keyboardSize());
        xFrac = controls.keyboardX();
        yFrac = controls.keyboardY();
        minSizeFrac = SIZE_MIN;
    }

    /** Reads where the floating keyboard is after the controls were reset. */
    void reloadFromControls() {
        if (voice != null) voice.stop();
        separate = !embedded && controls.keyboardSeparate();
        loadPlacement();
        reset();
        layoutBoard();
        invalidate();
    }

    /** Moves the keyboard between floating over Windows and its own pane below Windows. */
    void setSeparate(boolean on) {
        if (embedded || separate == on) return;
        boolean wasVisible = getVisibility() == VISIBLE;
        separate = on;
        controls.setKeyboardSeparate(on);
        if (on) collapsed = false;
        else if (wasVisible) {
            collapsed = false;
            controls.setKeyboardCollapsed(false);
        } else collapsed = controls.keyboardCollapsed();
        reset();
        layoutBoard();
        invalidate();
        host.softChanged();
        if (wasVisible && !collapsed) panel.requestFocus();
    }

    // ---- Preferences shared with the rest of the app ----

    // Independent of the Windows desktop theme. 0 follows Android, 1 is light, 2 is dark.
    static boolean light(Context context) {
        int mode = Controls.of(context).keyboardTheme();
        if (mode != 0) return mode == 1;
        Configuration system = android.content.res.Resources.getSystem().getConfiguration();
        return (system.uiMode & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean splitMode() {
        return !embedded && controls.keyboardMode() == 1;
    }

    private void applyColors() {
        boolean light = light(host);
        paneColor = light ? 0xFFE9E7E9 : 0xFF0E0F11;
        if (light) {
            windowColor = 0x66F7F3F4;
            keyColor = 0xE8FFFFFF;
            specialColor = 0xE0DCE0E5;
            lineColor = 0xB0B4B9C1;
            ink = 0xFF141518;
            faint = 0xFF5A6069;
            downBg = 0xFF2A2D32;
            downInk = 0xFFFFFFFF;
            latchedBg = 0xFF1A1C20;
            latchedInk = 0xFFFFFFFF;
        } else {
            windowColor = 0x6618191B;
            keyColor = 0xE02B2E33;
            specialColor = 0xDC1E2125;
            lineColor = 0xB03C4048;
            ink = 0xFFF2F3F5;
            faint = 0xFFA7ACB4;
            downBg = 0xFFE9EAEC;
            downInk = 0xFF17191C;
            latchedBg = 0xFFF0F1F2;
            latchedInk = 0xFF17191C;
        }
    }

    void refreshTheme() {
        applyColors();
        invalidate();
    }

    // ---- Show, hide, reset ----

    /** Opens the floating Windows keyboard for a text field, unless the user chose Android's keyboard there. */
    private boolean openForTyping() {
        if (!controls.preferredBuiltIn() || !host.keyboardControls()) return false;
        if (getVisibility() != VISIBLE) toggle();
        else {
            if (collapsed) setCollapsed(false);
            panel.showKeyboard(false);
        }
        return getVisibility() == VISIBLE;
    }

    void toggle() {
        if (!host.keyboardControls()) return;
        if (getVisibility() == VISIBLE) {
            close();
            return;
        }
        if (collapsed && !separate) {
            collapsed = false;
            controls.setKeyboardCollapsed(false);
        }
        panel.clearSticky();  // held modifiers of the Android key bar do not belong to this keyboard
        applyColors();
        panel.showKeyboard(false);
        setVisibility(VISIBLE);
        layoutBoard();
        invalidate();
        if (!embedded) host.softChanged();
        panel.requestFocus();
    }

    /** Shrinks the floating keyboard to a small bar in the corner (or brings it back), remembered across sessions. */
    private void setCollapsed(boolean value) {
        if (embedded || separate || collapsed == value) return;
        if (value && voice != null) voice.stop();
        collapsed = value;
        controls.setKeyboardCollapsed(value);
        reset();
        layoutBoard();
        invalidate();
        host.softChanged();
        if (!value) panel.requestFocus();
    }

    void close() {
        if (getVisibility() != VISIBLE) return;
        if (voice != null) voice.stop();
        reset();
        setVisibility(GONE);
        if (!embedded) {
            host.softKeyboardPaneTop(0);
            host.softChanged();
        }
        panel.requestFocus();
    }

    /** Lets every key that is down go up, and stops the repeat. */
    void reset() {
        removeCallbacks(repeat);
        for (int i = 0; i < presses.size(); i++) release(presses.valueAt(i), false);
        presses.clear();
        caps = false;
        invalidate();
    }

    /** The screen has another app or dialog; voice stops unless it is waiting for the microphone permission. */
    void onFocusLost() {
        reset();
        if (voice != null) voice.focusLost();
    }

    /** The answer to the microphone permission dialog for voice typing. */
    void micPermission(boolean granted) {
        if (voice != null) voice.permission(granted);
    }

    @Override protected void onDetachedFromWindow() {
        if (voice != null) voice.stop();
        reset();
        if (!embedded) host.softKeyboardPaneTop(0);
        super.onDetachedFromWindow();
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
        int bottom = in.getSystemWindowInsetBottom();
        if (bottom != navBottom) navBottom = Math.max(dp(4), bottom);
        layoutBoard();
        invalidate();
        return super.onApplyWindowInsets(in);
    }

    // ---- Layout ----

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        layoutBoard();
    }

    private void layoutBoard() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (embedded) {
            win.set(0, 0, w, h);
            header.setEmpty();
            moreRect.setEmpty();
            stopRect.setEmpty();
            headerH = 0;
            rowPx = h / 6f;
            unit = w / 16f;
            layoutKeysFull(0, rowPx, w);
            return;
        }
        if (separate) {
            layoutSeparate(w, h);
            return;
        }
        paneTop = 0;
        host.softKeyboardPaneTop(0);
        if (collapsed) {
            layoutPill(w, h);
            return;
        }
        Insets cut = camera();
        float availW = Math.max(1, w - cut.left - cut.right);
        float targetW = TARGET_DP * density * 16f;
        // The full PC layout has sixteen key units across. Keep every key at a finger-sized target
        // while the screen has room for it; Android's keyboard is the default for ordinary typing.
        minSizeFrac = Math.max(SIZE_MIN, Math.min(SIZE_MAX, targetW / availW));
        float scale = Math.max(clampSize(sizeFrac), minSizeFrac);
        boardW = Math.max(1, Math.round(Math.min(w * scale, availW)));
        unit = boardW / 16f;
        headerH = dpF(TARGET_DP);
        float bottom = h - navBottom;
        float topMin = topPad + cut.top;
        float maxRow = (bottom - topMin - headerH - dpF(2)) / 6f;
        rowPx = Math.min(dpF(TARGET_DP), Math.max(dpF(20), maxRow));
        boardH = headerH + rowPx * 6;
        freeW = Math.max(0, availW - boardW);
        freeH = Math.max(0, bottom - topMin - boardH);
        float left = cut.left + freeW * clamp01(xFrac);
        float top = topMin + freeH * clamp01(yFrac);
        win.set(left, top, left + boardW, top + boardH);
        header.set(win.left, win.top, win.right, win.top + headerH);
        moreRect.set(header.left, header.top, header.left + dpF(TARGET_DP), header.bottom);
        if (voiceOn) stopRect.set(header.right - dpF(TARGET_DP), header.top, header.right, header.bottom);
        else stopRect.setEmpty();
        float boardTop = win.top + headerH;
        if (splitMode()) layoutKeysSplit(boardTop, rowPx, boardW);
        else layoutKeysFull(boardTop, rowPx, boardW);
    }

    /** The keyboard's own pane below Windows: full width, six rows, no floating or dragging. */
    private void layoutSeparate(int w, int h) {
        Insets cut = camera();
        float availW = Math.max(1, w - cut.left - cut.right);
        boardW = Math.max(1, Math.round(availW));
        unit = boardW / 16f;
        headerH = dpF(TARGET_DP);
        float bottom = h - navBottom;
        boolean wide = w > h;
        float maxH = Math.max(headerH + 6f * dpF(22), h * (wide ? 0.62f : 0.68f));
        float maxRow = (maxH - headerH) / 6f;
        rowPx = Math.min(dpF(TARGET_DP), Math.max(dpF(22), maxRow));
        boardH = headerH + rowPx * 6f;
        float top = Math.round(Math.max(cut.top, bottom - boardH));
        float left = cut.left + (availW - boardW) / 2f;
        win.set(left, top, left + boardW, top + boardH);
        paneTop = top;
        header.set(win.left, win.top, win.right, win.top + headerH);
        moreRect.set(header.left, header.top, header.left + dpF(TARGET_DP), header.bottom);
        if (voiceOn) stopRect.set(header.right - dpF(TARGET_DP), header.top, header.right, header.bottom);
        else stopRect.setEmpty();
        freeW = freeH = 0;
        float boardTop = win.top + headerH;
        if (splitMode()) layoutKeysSplit(boardTop, rowPx, boardW);
        else layoutKeysFull(boardTop, rowPx, boardW);
        host.softKeyboardPaneTop(getVisibility() == VISIBLE ? Math.round(paneTop) : 0);
    }

    /** Space the camera cutout takes at the top and sides of this view, in pixels. */
    private Insets camera() {
        WindowInsets in = getRootWindowInsets();
        return in == null ? Insets.NONE : Older.camera(in);
    }

    /** While collapsed the board is a small draggable bar; a tap brings the whole keyboard back. */
    private void layoutPill(int w, int h) {
        pillLabel = "\u25B4 " + host.getString(R.string.soft_title);
        float basePx = sp(13);
        measure.setTextSize(basePx);
        float tw = measure.measureText(pillLabel);
        Insets cut = camera();
        float availW = Math.max(1, w - cut.left - cut.right);
        pillH = dpF(TARGET_DP);
        float maxW = Math.max(dpF(64), Math.min(availW, w * 0.72f));
        pillW = Math.min(maxW, Math.max(dpF(72), tw + dpF(24)));
        pillFont = tw + dpF(24) <= maxW ? basePx : Math.max(dpF(8), basePx * (pillW - dpF(18)) / Math.max(1f, tw));
        float bottom = h - navBottom;
        float topMin = topPad + cut.top;
        freeW = Math.max(0, availW - pillW);
        freeH = Math.max(0, bottom - topMin - pillH);
        float left = cut.left + freeW * clamp01(xFrac);
        float top = topMin + freeH * clamp01(yFrac);
        win.set(left, top, left + pillW, top + pillH);
        header.setEmpty();
        moreRect.setEmpty();
        stopRect.setEmpty();
        for (RectF c : cells) c.setEmpty();
        boardW = pillW;
        boardH = pillH;
    }

    private void layoutKeysFull(float top, float rows, float width) {
        float u = width / 16f, originX = win.left;
        for (int i = 0; i < COUNT; i++) {
            Key k = keys.get(i);
            RectF c = cells[i];
            if (k.kind == SPACE_R) {
                c.setEmpty();
                continue;
            }
            float kw = k.kind == SPACE ? SPACE_FULL : k.w;
            c.set(originX + k.x * u, top + k.y * rows, originX + (k.x + kw) * u, top + (k.y + 1) * rows);
            fitKey(i, c);
        }
    }

    private void layoutKeysSplit(float top, float rows, float width) {
        float side = dpF(4), gap = Math.max(dpF(20), Math.min(dpF(48), width * 0.08f));
        float half = (width - 2 * side - gap) / 2f;
        float leftX = win.left + side, rightX = win.left + width - side - half;
        float scaleL = half / (LEFT_MAX - LEFT_MIN), scaleR = half / (RIGHT_MAX - RIGHT_MIN);
        for (int i = 0; i < COUNT; i++) {
            Key k = keys.get(i);
            RectF c = cells[i];
            boolean left = k.x + k.w / 2f < 8f;
            if (left) c.set(leftX + (k.x - LEFT_MIN) * scaleL, top + k.y * rows, leftX + (k.x + k.w - LEFT_MIN) * scaleL, top + (k.y + 1) * rows);
            else c.set(rightX + (k.x - RIGHT_MIN) * scaleR, top + k.y * rows, rightX + (k.x + k.w - RIGHT_MIN) * scaleR, top + (k.y + 1) * rows);
            fitKey(i, c);
        }
    }

    private void fitKey(int i, RectF c) {
        Key k = keys.get(i);
        float insetX = Math.max(dpF(0.6f), Math.min(dpF(1.5f), rowPx * 0.045f));
        float maxW = c.width() - 2 * insetX - dpF(1.2f), maxH = Math.max(dpF(9), Math.min(c.height() * 0.42f, dpF(20)));
        String longest = k.label.length() >= k.shifted.length() ? k.label : k.shifted;
        if (longest.isEmpty()) longest = "M";
        fontPx[i] = Math.max(dpF(8), Math.min(maxH, maxW / measureRatio(longest)));
    }

    /** How wide a text is in ems, whatever the size of the paint. */
    private float measureRatio(String s) {
        measure.setTextSize(100f);
        return Math.max(0.3f, measure.measureText(s) / 100f);
    }

    private boolean insideWin(float x, float y) {
        return !win.isEmpty() && win.contains(x, y);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (!embedded && e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            boolean inside = separate ? e.getY() >= paneTop : insideWin(e.getX(), e.getY());
            if (!inside) return false;
        }
        return super.dispatchTouchEvent(e);
    }

    private int keyAt(float x, float y) {
        for (int i = 0; i < COUNT; i++) if (!cells[i].isEmpty() && cells[i].contains(x, y)) return i;
        return -1;
    }

    // ---- Drawing ----

    @Override protected void onDraw(Canvas canvas) {
        if (separate) {
            fill.setColor(paneColor);
            canvas.drawRect(0, paneTop, getWidth(), getHeight(), fill);
        }
        if (win.isEmpty()) return;
        if (collapsed) {
            drawPill(canvas);
            return;
        }
        float round = dp(10);
        fill.setColor(windowColor);
        canvas.drawRoundRect(win, round, round, fill);
        if (!embedded) drawHeader(canvas);
        boolean shift = shiftOn();
        for (int i = 0; i < COUNT; i++) {
            RectF c = cells[i];
            if (c.isEmpty()) continue;
            drawKey(canvas, i, shift);
        }
    }

    private void drawPill(Canvas canvas) {
        float rad = Math.min(win.height() / 2f, dpF(15));
        fill.setColor(windowColor);
        canvas.drawRoundRect(win, rad, rad, fill);
        line.setColor(lineColor);
        line.setStrokeWidth(dpF(1));
        canvas.drawRoundRect(win, rad, rad, line);
        text.setTextSize(pillFont);
        text.setColor(ink);
        Paint.FontMetrics fm = text.getFontMetrics();
        canvas.drawText(pillLabel, win.centerX(), win.centerY() - (fm.ascent + fm.descent) / 2f, text);
    }

    private void drawHeader(Canvas canvas) {
        line.setColor(lineColor);
        line.setStrokeWidth(dpF(1));
        canvas.drawLine(header.left, header.bottom, header.right, header.bottom, line);
        drawHeaderButton(canvas, moreRect, "...", false);
        if (!stopRect.isEmpty()) drawHeaderButton(canvas, stopRect, "\u25A0", true);
        // The title and voice status are part of the drag handle between the corner button and the stop button.
        float left = moreRect.right + dp(2), right = (stopRect.isEmpty() ? header.right : stopRect.left) - dp(2);
        if (right - left > dp(20)) {
            title.setColor(voiceOn ? ink : faint);
            String label = voiceOn ? (voiceStatus.isEmpty() ? host.getString(R.string.voice_listening) : voiceStatus)
                    : host.getString(R.string.soft_title);
            float px = Math.min(sp(13), (right - left) / Math.max(0.3f, measureRatio(label)));
            title.setTextSize(Math.max(dpF(9), px));
            Paint.FontMetrics fm = title.getFontMetrics();
            CharSequence shown = TextUtils.ellipsize(label, title, right - left, TextUtils.TruncateAt.END);
            canvas.drawText(shown.toString(), (left + right) / 2f, header.centerY() - (fm.ascent + fm.descent) / 2f, title);
        }
    }

    private void drawHeaderButton(Canvas canvas, RectF r, String label, boolean on) {
        float inset = dpF(4);
        capRect.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset);
        float rad = dp(9);
        fill.setColor(on ? latchedBg : specialColor);
        canvas.drawRoundRect(capRect, rad, rad, fill);
        line.setColor(on ? latchedBg : lineColor);
        line.setStrokeWidth(dpF(0.8f));
        canvas.drawRoundRect(capRect, rad, rad, line);
        float maxPx = label.equals("...") ? sp(18) : sp(14);
        float px = Math.min(maxPx, capRect.width() * 0.7f / Math.max(0.3f, measureRatio(label)));
        text.setTextSize(Math.max(dpF(9), px));
        text.setColor(on ? latchedInk : ink);
        Paint.FontMetrics fm = text.getFontMetrics();
        canvas.drawText(label, capRect.centerX(), capRect.centerY() - (fm.ascent + fm.descent) / 2f, text);
    }

    private void drawKey(Canvas canvas, int i, boolean shift) {
        Key k = keys.get(i);
        RectF c = cells[i];
        float insetX = Math.max(dpF(0.6f), Math.min(dpF(1.5f), rowPx * 0.045f));
        float insetTop = Math.max(dpF(0.6f), Math.min(dpF(1.6f), rowPx * 0.05f));
        float insetBottom = Math.max(dpF(0.8f), Math.min(dpF(2.2f), rowPx * 0.065f));
        capRect.set(c.left + insetX, c.top + insetTop, c.right - insetX, c.bottom - insetBottom);
        float rad = dp(Math.min(6, Math.max(2, (int) (rowPx * 0.14f))));
        boolean down = pressed(i);
        boolean latched = latched(i);
        int bg, fg;
        if (down) {
            bg = downBg;
            fg = downInk;
        } else if (latched) {
            bg = latchedBg;
            fg = latchedInk;
        } else {
            bg = k.special ? specialColor : keyColor;
            fg = ink;
        }
        fill.setColor(bg);
        canvas.drawRoundRect(capRect, rad, rad, fill);
        line.setColor(down || latched ? bg : lineColor);
        line.setStrokeWidth(dpF(0.8f));
        canvas.drawRoundRect(capRect, rad, rad, line);
        if (k.kind == WIN) {
            drawWin(canvas, capRect, fg);
            return;
        }
        String label = currentLabel(i, shift);
        if (label.isEmpty()) return;
        text.setTextSize(fontPx[i]);
        text.setColor(fg);
        Paint.FontMetrics fm = text.getFontMetrics();
        canvas.drawText(label, capRect.centerX(), capRect.centerY() - (fm.ascent + fm.descent) / 2f, text);
    }

    private void drawWin(Canvas canvas, RectF r, int color) {
        float cx = r.centerX(), cy = r.centerY();
        float size = Math.min(r.width() * 0.22f, r.height() * 0.24f);
        float gap = Math.max(dpF(1), size * 0.16f);
        fill.setColor(color);
        canvas.drawRect(cx - size, cy - size, cx - gap, cy - gap, fill);
        canvas.drawRect(cx + gap, cy - size, cx + size, cy - gap, fill);
        canvas.drawRect(cx - size, cy + gap, cx - gap, cy + size, fill);
        canvas.drawRect(cx + gap, cy + gap, cx + size, cy + size, fill);
    }

    private boolean shiftOn() {
        if ((panel.latched() & PanelView.SHIFT) != 0) return true;
        for (int i = 0; i < presses.size(); i++) {
            Press p = presses.valueAt(i);
            if (p.key < 0 || !p.active) continue;
            Key k = keys.get(p.key);
            if (k.kind == MOD && (k.vk == 0xA0 || k.vk == 0xA1)) return true;
        }
        return false;
    }

    private String currentLabel(int i, boolean shift) {
        Key k = keys.get(i);
        boolean letter = k.kind == NORMAL && k.label.length() == 1 && Character.isLetter(k.label.charAt(0));
        if (letter) return (caps != shift) ? k.shifted : k.label;
        return shift ? k.shifted : k.label;
    }

    private boolean pressed(int i) {
        for (int n = 0; n < presses.size(); n++) {
            Press p = presses.valueAt(n);
            if (p.active && p.key == i) return true;
        }
        return false;
    }

    private static int maskOf(int vk) {
        switch (vk) {
            case 0xA0: case 0xA1: return PanelView.SHIFT;
            case 0xA2: case 0xA3: return PanelView.CTRL;
            case 0xA4: case 0xA5: return PanelView.ALT;
            case 0x5B: case 0x5C: return PanelView.WIN;
            default: return 0;
        }
    }

    private static int modVkForOnce(int bit) {
        switch (bit) {
            case PanelView.SHIFT: return 0x10;
            case PanelView.CTRL: return 0x11;
            case PanelView.ALT: return 0x12;
            case PanelView.WIN: return 0x5B;
            default: return 0;
        }
    }

    private boolean latched(int i) {
        Key k = keys.get(i);
        if (k.kind == CAPS) return caps;
        if (k.kind == MOD || k.kind == WIN) return (panel.latched() & maskOf(k.vk)) != 0;
        return false;
    }

    // ---- Touch ----

    private static final class Press {
        int key = -1;          // key index, or -1
        int chip = CHIP_NONE;  // header chip pressed
        boolean headerDrag;
        boolean active = true;
        boolean keyDown;
        boolean modHold;       // a modifier finger, not sent yet
        boolean modSent;       // its key down went to Windows
        boolean modUsed;       // another key went down while it was held
        int onceMask;          // latched modifiers applied to this key, let go when it does
        float downRawX, downRawY, startX, startY;
        boolean moving;
        boolean repeatable;
        long nextRepeatAt;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = e.getActionIndex(), id = e.getPointerId(idx);
                down(id, e.getX(idx), e.getY(idx), e.getRawX(idx), e.getRawY(idx));
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int p = 0; p < e.getPointerCount(); p++) {
                    Press pr = presses.get(e.getPointerId(p));
                    if (pr != null && pr.headerDrag && pr.active) dragHeader(pr, e.getRawX(p), e.getRawY(p));
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                int idx = e.getActionIndex(), id = e.getPointerId(idx);
                Press pr = presses.get(id);
                if (pr != null) {
                    if (pr.chip != CHIP_NONE) chipUp(pr, e.getX(idx), e.getY(idx));
                    release(pr, e.getActionMasked() == MotionEvent.ACTION_UP);
                    presses.remove(id);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                cancelAll();
                return true;
            }
            default:
                return true;
        }
    }

    private void down(int id, float x, float y, float rawX, float rawY) {
        Press p = new Press();
        presses.put(id, p);
        if (collapsed) {
            if (!win.contains(x, y)) return;
            p.headerDrag = true;
            p.downRawX = rawX;
            p.downRawY = rawY;
            p.startX = xFrac;
            p.startY = yFrac;
            return;
        }
        if (!embedded) {
            if (moreRect.contains(x, y)) {
                p.chip = CHIP_MORE;
                invalidate();
                return;
            }
            if (!stopRect.isEmpty() && stopRect.contains(x, y)) {
                p.chip = CHIP_VOICE;
                invalidate();
                return;
            }
            if (header.contains(x, y)) {
                if (separate) return;
                p.headerDrag = true;
                p.downRawX = rawX;
                p.downRawY = rawY;
                p.startX = xFrac;
                p.startY = yFrac;
                invalidate();
                return;
            }
        }
        int ki = keyAt(x, y);
        if (ki < 0) return;
        p.key = ki;
        Key k = keys.get(ki);
        switch (k.kind) {
            case MOD:
            case WIN:
                p.modHold = true;
                break;
            case CAPS:
                caps = !caps;
                panel.screenKey(k.vk, true);
                panel.screenKey(k.vk, false);
                break;
            default:
                pressNormal(p, k);
                break;
        }
        invalidate();
    }

    private void pressNormal(Press p, Key k) {
        // Modifiers that fingers hold down now go down first and are used by this key.
        for (int i = 0; i < presses.size(); i++) {
            Press q = presses.valueAt(i);
            if (q == p || q.key < 0 || !q.modHold) continue;
            Key mk = keys.get(q.key);
            if (!q.modSent) {
                panel.screenKey(mk.vk, true);
                q.modSent = true;
            }
            q.modUsed = true;
        }
        // What was latched goes down for this key once, unless a finger already holds that modifier.
        int latched = panel.latched();
        if (latched != 0) {
            int held = 0;
            for (int i = 0; i < presses.size(); i++) {
                Press q = presses.valueAt(i);
                if (q.key >= 0 && q.modHold) held |= maskOf(keys.get(q.key).vk);
            }
            int once = latched & ~held;
            panel.latch(latched);  // clears every latched modifier
            p.onceMask = once;
            for (int bit = 1; bit <= PanelView.WIN; bit <<= 1) {
                if ((once & bit) != 0) {
                    int mvk = modVkForOnce(bit);
                    if (mvk != 0) panel.screenKey(mvk, true);
                }
            }
        }
        panel.screenKey(k.vk, true);
        p.keyDown = true;
        // Every key but Caps and the modifiers repeats while a finger stays on it, as on a PC.
        p.repeatable = true;
        p.nextRepeatAt = SystemClock.uptimeMillis() + 420;
        scheduleRepeat(p);
    }

    private void scheduleRepeat(Press p) {
        long delay = Math.max(1, p.nextRepeatAt - SystemClock.uptimeMillis());
        postDelayed(repeat, delay);
    }

    private void repeatTick() {
        long now = SystemClock.uptimeMillis();
        long next = Long.MAX_VALUE;
        boolean any = false;
        for (int i = 0; i < presses.size(); i++) {
            Press p = presses.valueAt(i);
            if (!p.active || !p.keyDown || !p.repeatable) continue;
            if (now >= p.nextRepeatAt) {
                Key k = keys.get(p.key);
                panel.screenKey(k.vk, true);
                p.nextRepeatAt = now + 48;
            }
            next = Math.min(next, p.nextRepeatAt);
            any = true;
        }
        if (any) postDelayed(repeat, Math.max(1, next - SystemClock.uptimeMillis()));
    }

    private void dragHeader(Press p, float rawX, float rawY) {
        if (separate || (freeW <= 0 && freeH <= 0)) return;
        // Start from the saved fraction, not from the pixels of the window: the camera cutout shifts both sides.
        float movedX = freeW > 0 ? clamp01(p.startX + (rawX - p.downRawX) / freeW) : xFrac;
        float movedY = freeH > 0 ? clamp01(p.startY + (rawY - p.downRawY) / freeH) : yFrac;
        float dx = Math.abs(movedX - xFrac) * freeW, dy = Math.abs(movedY - yFrac) * freeH;
        if (!p.moving && dx < touchSlop * 0.6f && dy < touchSlop * 0.6f) return;
        p.moving = true;
        if (movedX == xFrac && movedY == yFrac) return;
        xFrac = movedX;
        yFrac = movedY;
        layoutBoard();
        invalidate();
    }

    /** The floating keyboard's width as a percentage of the screen, never smaller than finger-sized keys allow. */
    private void showSizeDialog() {
        android.widget.LinearLayout box = new android.widget.LinearLayout(host);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, 0);
        android.widget.TextView value = new android.widget.TextView(host);
        value.setTextSize(18);
        value.setGravity(android.view.Gravity.CENTER);
        box.addView(value);
        android.widget.SeekBar bar = new android.widget.SeekBar(host);
        float low = Math.max(SIZE_MIN, Math.min(SIZE_MAX, minSizeFrac));
        int lowPct = Math.round(low * 100f);
        int highPct = Math.round(SIZE_MAX * 100f);
        final float[] lowFrac = {lowPct / 100f};
        int steps = Math.max(1, highPct - lowPct);
        bar.setMax(steps);
        int startPct = Math.max(lowPct, Math.min(highPct, Math.round(Math.max(sizeFrac, low) * 100f)));
        bar.setProgress(startPct - lowPct);
        value.setText(startPct + "%");
        box.addView(bar);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                float next = lowFrac[0] + (float) progress / 100f;
                value.setText(Math.round(next * 100f) + "%");
                if (!fromUser || next == sizeFrac) return;
                sizeFrac = clampSize(next);
                controls.setKeyboardSize(sizeFrac);
                layoutBoard();
                invalidate();
            }

            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        new android.app.AlertDialog.Builder(host)
                .setTitle(R.string.soft_size)
                .setView(box)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** One compact corner button holds every layout, size, voice and switch action. */
    private void showMenu() {
        ArrayList<String> items = new ArrayList<>();
        ArrayList<Integer> actions = new ArrayList<>();
        items.add(host.getString(R.string.soft_voice));
        actions.add(0);
        items.add(host.getString(splitMode() ? R.string.soft_full : R.string.soft_split));
        actions.add(1);
        if (!separate) {
            items.add(host.getString(R.string.soft_size));
            actions.add(2);
        }
        items.add(host.getString(R.string.soft_ime));
        actions.add(3);
        items.add(host.getString(separate ? R.string.soft_float : R.string.soft_separate));
        actions.add(4);
        if (!separate) {
            items.add(host.getString(R.string.soft_collapse));
            actions.add(5);
        }
        items.add(host.getString(R.string.soft_hide));
        actions.add(6);
        new android.app.AlertDialog.Builder(host)
                .setTitle(R.string.soft_title)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    int action = actions.get(which);
                    switch (action) {
                        case 0:
                            if (voice != null) voice.toggle();
                            break;
                        case 1:
                            controls.setKeyboardMode(splitMode() ? 0 : 1);
                            layoutBoard();
                            invalidate();
                            break;
                        case 2:
                            showSizeDialog();
                            break;
                        case 3:
                            close();
                            panel.showKeyboard(true);
                            break;
                        case 4:
                            setSeparate(!separate);
                            break;
                        case 5:
                            setCollapsed(true);
                            break;
                        case 6:
                            close();
                            break;
                        default:
                            break;
                    }
                }).show();
    }

    private void chipUp(Press p, float x, float y) {
        if (p.key >= 0) return;  // key chips never set key
        switch (p.chip) {
            case CHIP_MORE:
                if (moreRect.contains(x, y)) showMenu();
                break;
            case CHIP_VOICE:
                if (!stopRect.isEmpty() && stopRect.contains(x, y) && voice != null) voice.toggle();
                break;
            default:
                break;
        }
    }

    private void release(Press p, boolean up) {
        p.active = false;
        p.repeatable = false;
        if (p.chip != CHIP_NONE) {
            invalidate();
            return;
        }
        if (p.headerDrag) {
            if (p.moving) controls.setKeyboardPosition(xFrac, yFrac);
            else if (collapsed) setCollapsed(false);
            invalidate();
            return;
        }
        if (p.key < 0) return;
        Key k = keys.get(p.key);
        if (p.modHold) {
            if (p.modSent) {
                panel.screenKey(k.vk, false);
                p.modSent = false;
            } else if (up && k.kind == WIN && (panel.latched() & PanelView.WIN) != 0) {
                panel.latch(PanelView.WIN);  // let it go and press Win once: Start
                panel.press(0x5B);
            } else if (up) {
                panel.latch(maskOf(k.vk));
            }
        }
        if (p.keyDown) {
            panel.screenKey(k.vk, false);
            for (int bit = 1; bit <= PanelView.WIN; bit <<= 1) {
                if ((p.onceMask & bit) != 0) {
                    int mvk = modVkForOnce(bit);
                    if (mvk != 0) panel.screenKey(mvk, false);
                }
            }
            p.keyDown = false;
        }
        invalidate();
    }

    private void cancelAll() {
        removeCallbacks(repeat);
        for (int i = 0; i < presses.size(); i++) release(presses.valueAt(i), false);
        presses.clear();
        invalidate();
    }
}
