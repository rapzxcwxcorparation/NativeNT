package com.forhernt.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** What the desktop and the windows of single programs have in common: the panel, its bar and the keys. */
abstract class PanelActivity extends Activity implements Link.Listener {
    protected Session session;
    protected PanelView panel;
    protected FrameLayout bar;
    private LinearLayout barPages;
    private TextView barClose;
    private ScrollView barFrame;
    private LinearLayout front, groupHost, target;  // home, one group screen, and where builders add rows
    private LinearLayout tileRow;
    private int tileInRow, currentGroup = -1;
    private static final int GROUP_CONTROLS = 0, GROUP_DESKTOP = 1, GROUP_SYSTEM = 2, GROUP_MAINTENANCE = 3,
            GROUP_KEYBOARD = 4, GROUP_MOUSE = 5, GROUP_CAMERA = 6;

    /** One reachable row of the bar, for a game controller's D-pad. */
    private static final class MenuEntry {
        final View view;
        android.graphics.drawable.Drawable base;
        final Runnable action;
        final android.widget.Switch toggle;
        MenuEntry(View v, Runnable a, android.widget.Switch sw) {
            view = v;
            base = v.getBackground();
            action = a;
            toggle = sw;
        }
    }
    private final java.util.List<MenuEntry> menuHome = new java.util.ArrayList<>();
    private final java.util.List<MenuEntry> menuGroup = new java.util.ArrayList<>();
    private int menuAt = -1;
    private MenuEntry menuShown;
    private int padHat;
    private long padKeyAt;
    private MouseDock mouseDock;
    private ScreenKeys screenKeys;
    private boolean keyboardShown;
    private View desktopKeyboardShortcut;
    protected final Handler main = new Handler(Looper.getMainLooper());
    private boolean shown;
    private static boolean keepsCrashes;
    private LocaleList language;
    private String theme;
    private TextView handle;
    private KeyRow keys;
    private ModeBar modeBar;
    private SoftKeys soft;
    private LinearLayout externalBar;
    private final java.util.List<TextView> externalChips = new java.util.ArrayList<>();
    private LinearLayout externalTop;
    private TextView externalReturn;
    private int externalLeftInset;
    private TextView externalResolution;
    private TextView externalStatus, externalKeysButton, externalSoftButton, externalImeButton;
    private TextView externalPadButton, externalNumButton, externalHideButton, externalGrip;
    private ExternalKeyboard externalKeys;
    private boolean wantsExternalKeys, useSoft, useNumbers, rightHidden, compactExternal;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Older.themed(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        session = Session.get(this);
        language = getResources().getConfiguration().getLocales();
        theme = theme(getResources().getConfiguration());
        session.setTheme(theme);
        if (!keepsCrashes) Report.keepCrashes(getApplicationContext());
        keepsCrashes = true;
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackPressed);
        }
    }

    /**
     * Another language does not make a new activity, as it would by itself: without the old one Windows would be turned
     * off, or its program started once more.
     */
    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        keyboardColors();
        if (!theme(c).equals(theme)) {
            theme = theme(c);
            session.setTheme(theme);
            onLook();
        }
        if (c.getLocales().equals(language)) return;
        language = c.getLocales();
        onLook();
        Language.changed(this, session);
    }

    /** Android's theme, or the one chosen for this app, by the name that the shell knows it by (shell/ui.cpp). */
    private static String theme(Configuration c) {
        return (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES ? "dark" : "light";
    }

    /** What stays on the screen is to be in another language, or to have other colours. */
    protected void onLook() {
        if (panel == null) return;
        handle.setContentDescription(getString(R.string.bar_handle));
        colorBar();
        keys.color();
        mouseDock.color();
        if (modeBar != null) modeBar.color();
        screenKeys.color();
        colorKeyboardButton();
        bar.setVisibility(View.GONE);
        makeBar();
    }

    private void colorBar() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.bar));
        bg.setStroke(dp(1), getColor(R.color.bar_line));
        bg.setCornerRadius(dp(12));
        bar.setBackground(bg);
        bar.setClipToOutline(true);
        barClose.setContentDescription(getString(R.string.close));
        barClose.setTextColor(getColor(R.color.ink));
        GradientDrawable corner = new GradientDrawable();
        corner.setColor((getColor(R.color.ink) & 0xFFFFFF) | 0x16000000);
        float radius = dp(12);
        corner.setCornerRadii(new float[] {0, 0, radius, radius, 0, 0, radius, radius});
        barClose.setBackground(new InsetDrawable(corner, 0, dp(1), dp(1), 0));
        barFrame.setLayoutDirection(getResources().getConfiguration().getLayoutDirection());
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(getColor(R.color.grip));
        grip.setStroke(dp(1), getColor(R.color.grip_line));
        float r = dp(8);
        grip.setCornerRadii(new float[] {0, 0, r, r, r, r, 0, 0});
        handle.setTextColor(getColor(R.color.ink));
        handle.setBackground(new InsetDrawable(grip, -dp(1), 0, dp(12), 0));
        handle.setPadding(0, 0, dp(12), dp(4));  // after the background, which brings its own
    }

    /** The bar's home has four clear groups; nothing is hidden on a second page. */
    protected void makeBar() {
        menuHome.clear();
        menuGroup.clear();
        menuAt = -1;
        menuShown = null;
        currentGroup = -1;
        barPages.removeAllViews();
        front = page();
        groupHost = page();
        groupHost.setVisibility(View.GONE);
        target = front;
        tileRow = null;
        tileInRow = 0;
        barTile(R.string.group_controls, R.drawable.ic_menu_mouse, () -> showGroup(GROUP_CONTROLS));
        barTile(R.string.group_desktop, R.drawable.ic_menu_display, () -> showGroup(GROUP_DESKTOP));
        barTile(R.string.group_system, R.drawable.ic_menu_programs, () -> showGroup(GROUP_SYSTEM));
        barTile(R.string.group_maintenance, R.drawable.ic_menu_about, () -> showGroup(GROUP_MAINTENANCE));
        target = null;
        tileRow = null;
        View extra = card();
        if (extra != null) front.addView(extra);
        showHome();
    }

    /** What the bar's home has below its groups, null for nothing. */
    protected View card() {
        return null;
    }

    private static int groupTitle(int group) {
        switch (group) {
            case GROUP_CONTROLS: return R.string.group_controls;
            case GROUP_DESKTOP: return R.string.group_desktop;
            case GROUP_SYSTEM: return R.string.group_system;
            case GROUP_KEYBOARD: return R.string.bar_keyboard;
            case GROUP_MOUSE: return R.string.mouse_pad;
            case GROUP_CAMERA: return R.string.camera_phone;
            default: return R.string.group_maintenance;
        }
    }

    private void showHome() {
        currentGroup = -1;
        tileRow = null;
        tileInRow = 0;
        menuAt = 0;
        if (groupHost != null) {
            groupHost.removeAllViews();
            groupHost.setVisibility(View.GONE);
        }
        if (front != null) front.setVisibility(View.VISIBLE);
        if (barFrame != null) barFrame.scrollTo(0, 0);
        paintMenu();
    }

    private void showGroup(int group) {
        if (groupHost == null) return;
        currentGroup = group;
        clearMenuShown();
        menuGroup.clear();
        menuAt = 0;
        groupHost.removeAllViews();
        target = groupHost;
        tileRow = null;
        tileInRow = 0;
        TextView back = line(R.string.back, R.drawable.ic_menu_back, this::showHome);
        back.setContentDescription(getString(R.string.back));
        groupHost.addView(back);
        groupHost.addView(rule());
        TextView title = text(getString(groupTitle(group)), 16, getColor(R.color.ink));
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(dp(12), dp(2), dp(12), dp(6));
        groupHost.addView(title);
        switch (group) {
            case GROUP_CONTROLS: fillControlsGroup(); break;
            case GROUP_DESKTOP: fillDesktopGroup(); break;
            case GROUP_SYSTEM: fillSystemGroup(); break;
            case GROUP_KEYBOARD: fillKeyboardGroup(); break;
            case GROUP_MOUSE: fillMouseGroup(); break;
            case GROUP_CAMERA: fillCameraGroup(); break;
            default: fillMaintenanceGroup(); break;
        }
        target = null;
        tileRow = null;
        front.setVisibility(View.GONE);
        groupHost.setVisibility(View.VISIBLE);
        barFrame.scrollTo(0, 0);
        paintMenu();
    }

    private java.util.List<MenuEntry> activeMenu() {
        return currentGroup < 0 ? menuHome : menuGroup;
    }

    private void registerMenu(View view, Runnable action, android.widget.Switch toggle) {
        if (view == null) return;
        java.util.List<MenuEntry> list = activeMenu();
        if (!list.isEmpty() && list.get(list.size() - 1).view == view) return;
        list.add(new MenuEntry(view, action, toggle));
    }

    private void clearMenuShown() {
        if (menuShown == null) return;
        menuShown.view.setBackground(menuShown.base);
        menuShown = null;
    }

    /** Whether the row and all its holders are shown; a card may hide the row inside it. */
    private static boolean menuVisible(View v) {
        for (View at = v; at != null; ) {
            if (at.getVisibility() != View.VISIBLE) return false;
            android.view.ViewParent p = at.getParent();
            at = p instanceof View ? (View) p : null;
        }
        return true;
    }

    private void paintMenu() {
        clearMenuShown();
        if (bar == null || bar.getVisibility() != View.VISIBLE) return;
        java.util.List<MenuEntry> list = activeMenu();
        if (list.isEmpty()) return;
        if (menuAt < 0) menuAt = 0;
        if (menuAt >= list.size()) menuAt = list.size() - 1;
        if (!menuVisible(list.get(menuAt).view)) {
            int found = -1;
            for (int i = 0; i < list.size(); i++) {
                if (menuVisible(list.get(i).view)) {
                    found = i;
                    break;
                }
            }
            if (found < 0) return;
            menuAt = found;
        }
        MenuEntry entry = list.get(menuAt);
        entry.base = entry.view.getBackground();
        GradientDrawable hi = new GradientDrawable();
        hi.setColor(getColor(R.color.bar_rule));
        hi.setCornerRadius(dp(8));
        entry.view.setBackground(hi);
        menuShown = entry;
        if (barFrame != null) barFrame.requestChildFocus(entry.view, entry.view);
    }

    /** The next shown row in that direction, or where it was when there is none. */
    private int menuStep(java.util.List<MenuEntry> list, int from, int step) {
        int i = from;
        for (int n = 0; n < list.size(); n++) {
            i += step;
            if (i < 0 || i >= list.size()) return from;
            if (menuVisible(list.get(i).view)) return i;
        }
        return from;
    }

    private void selectMenu(int at) {
        java.util.List<MenuEntry> list = activeMenu();
        if (list.isEmpty()) return;
        menuAt = Math.max(0, Math.min(list.size() - 1, at));
        paintMenu();
    }

    private boolean menuPadKey(KeyEvent e) {
        final int key = e.getKeyCode();
        final boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (!down) return true;
        if (key == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (e.getRepeatCount() == 0) showBar(false);
            return true;
        }
        java.util.List<MenuEntry> list = activeMenu();
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_BUTTON_B) {
            if (e.getRepeatCount() > 0) return true;
            if (currentGroup >= 0) showHome();
            else showBar(false);
            return true;
        }
        if (list.isEmpty()) return true;
        final boolean group = currentGroup >= 0;
        final int at = Math.max(0, Math.min(list.size() - 1, menuAt < 0 ? 0 : menuAt));
        final MenuEntry entry = list.get(at);
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
                padKeyAt = SystemClock.uptimeMillis();
                selectMenu(menuStep(list, at, group ? -1 : -3));
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                padKeyAt = SystemClock.uptimeMillis();
                selectMenu(menuStep(list, at, group ? 1 : 3));
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                padKeyAt = SystemClock.uptimeMillis();
                if (group && entry.toggle != null && entry.toggle.isEnabled() && entry.toggle.isChecked()) {
                    entry.toggle.setChecked(false);
                } else if (!group) {
                    selectMenu(menuStep(list, at, -1));
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                padKeyAt = SystemClock.uptimeMillis();
                if (group && entry.toggle != null && entry.toggle.isEnabled() && !entry.toggle.isChecked()) {
                    entry.toggle.setChecked(true);
                } else if (!group) {
                    selectMenu(menuStep(list, at, 1));
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (e.getRepeatCount() == 0 && menuVisible(entry.view)) entry.action.run();
                return true;
            default:
                return true;
        }
    }

    private void fillControlsGroup() {
        switchRow(R.string.controls_keyboard, keyboardControls(), on -> setControls(on, mouseControls()));
        switchRow(R.string.controls_mouse, mouseControls(), on -> setControls(keyboardControls(), on));
        menuLine(R.string.bar_keyboard, R.drawable.ic_menu_keyboard, () -> showGroup(GROUP_KEYBOARD));
        menuLine(R.string.mouse_pad, R.drawable.ic_menu_mouse, () -> showGroup(GROUP_MOUSE));
        barButton(R.string.screen_keys, R.drawable.ic_menu_keys, () -> screenKeys.choose(this, this::matchScreenKeys));
        barButton(R.string.controls_reset, R.drawable.ic_menu_again, this::resetControls);
    }

    private void fillKeyboardGroup() {
        switchRow(R.string.controls_keyboard, keyboardControls(), on -> setControls(on, mouseControls()));
        switchRow(R.string.keyboard_builtin, prefersBuiltIn(), on -> {
            Controls.of(this).setPreferredBuiltIn(on);
            if (on) panel.showKeyboard(false);
            else if (soft != null) soft.close();
        });
        note(R.string.keyboard_builtin_about);
        switchRow(R.string.keyboard_separate, Controls.of(this).keyboardSeparate(), on -> {
            if (soft != null) soft.setSeparate(on);
            else Controls.of(this).setKeyboardSeparate(on);
        });
        note(R.string.keyboard_separate_about);
        switchRow(R.string.keyboard_button, wantsKeyboardButton(), on -> {
            Controls.of(this).setKeyboardButton(on);
            matchKeyboardButton();
        });
        switchRow(R.string.keyboard_back, backOpensKeyboard(), on -> {
            Controls.of(this).setKeyboardBack(on);
            matchKeyboardButton();
            if (on) Toast.makeText(this, R.string.keyboard_back_on, Toast.LENGTH_LONG).show();
        });
        barButton(R.string.keyboard_layouts, R.drawable.ic_menu_keyboard, () -> KeyboardLayouts.show(this));
        barButton(R.string.screen_keys, R.drawable.ic_menu_keys, () -> screenKeys.choose(this, this::matchScreenKeys));
    }

    private void fillMouseGroup() {
        switchRow(R.string.controls_mouse, mouseControls(), on -> setControls(keyboardControls(), on));
        android.widget.Switch mode = switchRow(R.string.bar_mouse, panel != null && panel.mouseMode(), on -> {
            if (panel != null && on != panel.mouseMode()) toggleMouseMode();
        });
        mode.setEnabled(mouseControls());
        android.widget.Switch capture = switchRow(R.string.bar_capture, wantsCapture(), on -> {
            Controls.of(this).setCapture(on);
            matchCapture();
            Toast.makeText(this, on ? R.string.capture_on : R.string.capture_off, Toast.LENGTH_LONG).show();
        });
        capture.setEnabled(mouseControls());
        android.widget.Switch dock = switchRow(R.string.mouse_dock, wantsDock(), on -> {
            Controls.of(this).setDockShown(on);
            refreshMouseDock();
            if (!on) Toast.makeText(this, R.string.mouse_dock_off, Toast.LENGTH_LONG).show();
        });
        dock.setEnabled(mouseControls());
        menuLine(getString(R.string.pointer_size, pointerSize()), R.drawable.ic_menu_mouse, () -> {
            int now = pointerSize(), next = now == 100 ? 75 : now == 75 ? 50 : now == 50 ? 150 : 100;
            Controls.of(this).setPointerSize(next);
            if (panel != null) panel.setPointerSize(next);
            if (session != null) session.external().syncSettings();
            refreshMouseDock();
            showGroup(GROUP_MOUSE);
        });
    }

    private void fillCameraGroup() {
        final boolean frontNow = Controls.of(this).cameraFront();
        final boolean[] frontState = {frontNow};
        android.widget.Switch torch = switchRow(R.string.camera_torch, !frontNow && Controls.of(this).cameraTorch(), on -> {
            if (frontState[0]) return;
            session.setCamera(false, on);
            Toast.makeText(this, on ? R.string.camera_torch_on : R.string.camera_torch_off, Toast.LENGTH_SHORT).show();
        });
        torch.setEnabled(!frontNow);
        switchRow(R.string.camera_front, frontNow, on -> {
            frontState[0] = on;
            session.setCamera(on, false);
            if (on) torch.setChecked(false);
            torch.setEnabled(!on);
        });
        note(R.string.camera_about);
    }

    private void fillDesktopGroup() {
        addDesktopItems();
        switchRow(R.string.bar_awake, session.wantsAwake(), on -> {
            session.wantAwake(on);
            Toast.makeText(this, on ? R.string.awake_on : R.string.awake_off, Toast.LENGTH_LONG).show();
        });
    }

    private void fillSystemGroup() {
        addSystemItems();
        menuLine(R.string.camera_phone, R.drawable.ic_menu_camera, () -> showGroup(GROUP_CAMERA));
        barButton(R.string.bar_volume, R.drawable.ic_menu_volume, this::showVolumeDialog);
        barButton(R.string.sleep_label, R.drawable.ic_menu_sleep, () -> session.sleep.show(this));
    }

    private void fillMaintenanceGroup() {
        addMaintenanceItems();
        barButton(R.string.help, R.drawable.ic_menu_help, () -> Help.show(this));
        barButton(R.string.bar_log, R.drawable.ic_menu_log, this::showLog);
    }

    /** What this kind of window adds to its groups. */
    protected void addDesktopItems() { }
    protected void addSystemItems() { }
    protected void addMaintenanceItems() { }

    private LinearLayout page() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        barPages.addView(l, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private View rule() {
        View v = new View(this);
        v.setBackgroundColor(getColor(R.color.bar_rule));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.setMargins(dp(4), dp(6), dp(4), dp(6));
        v.setLayoutParams(lp);
        return v;
    }

    boolean isShown() {
        return shown;
    }

    @Override
    protected void onStart() {
        super.onStart();
        getSystemService(InputManager.class).registerInputDeviceListener(devices, null);
        matchCapture();
        shown = true;
        session.sleep.visibilityChanged();
        if (panel != null) {
            panel.setSmoothWhenZoomed(savedSmoothZoom());
            panel.setScreenMode(savedScreenMode());
            panel.setZoomable(savedZoom());
            panel.setThreeFingerMenu(savedThreeFingerMenu());
            screenKeys.read();
            panel.post(this::onSize);
        }
    }

    /** Android ends what is on a display with the display: on that of Phone Link, when the computer disconnects. The user has closed nothing then. */
    boolean displayGone() {
        return !getWindowManager().getDefaultDisplay().isValid();
    }

    @Override
    protected void onStop() {
        getSystemService(InputManager.class).unregisterInputDeviceListener(devices);
        super.onStop();
        shown = false;
        onSize();
        session.sleep.visibilityChanged();
    }

    /** The panel has another size, or is seen again or no more. */
    protected abstract void onSize();

    /** Where this activity's input goes, null while there is nothing. */
    protected abstract Link link();

    /** The clipboard may only be read while the window has the focus. */
    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) session.nowAt(this);  // also during the setup: the focus does not come again when the desktop takes its place
        if (panel == null) return;
        if (!focused) {
            if (externalKeys != null) externalKeys.release();
            screenKeys.release();
            if (soft != null) soft.onFocusLost();
            panel.releaseKeys();
            if (session.gamepads() != null) session.gamepads().release();
            return;
        }
        keyboardColors();
        session.sendClipboard();
        if (link() != null) link().focus();
        matchCapture();
    }

    // ---- A mouse or trackpad for Windows alone ----

    private boolean held;  // a game turns its view with the mouse, which would stop at the edge of the screen

    private boolean wantsCapture() {
        return Controls.of(this).capture();
    }

    /** Android gives the pointer to one window that has the focus, and takes it back with the focus. */
    protected void matchCapture() {
        if (panel == null) return;
        boolean on = (wantsCapture() || held || isExternalOutputActive()) && hasWindowFocus() && bar.getVisibility() != View.VISIBLE && hasMouse();
        if (on && !panel.hasPointerCapture()) {
            // From 17 on Android makes a mouse out of a trackpad, unless asked for its fingers.
            // Read the API 37 constant by name so the app still compiles against SDK 36.
            if (Build.VERSION.SDK_INT >= 37) {
                try {
                    int mode = View.class.getField("POINTER_CAPTURE_MODE_ABSOLUTE").getInt(null);
                    panel.requestPointerCapture(mode);
                } catch (ReflectiveOperationException e) {
                    panel.requestPointerCapture();
                }
            } else {
                panel.requestPointerCapture();
            }
        } else if (!on && panel.hasPointerCapture()) panel.releasePointerCapture();
    }

    /** Whether the desktop is currently projected onto an external display. */
    protected boolean isExternalOutputActive() {
        return false;
    }

    /** Switches between the external display and the phone screen. */
    protected void onSwitchDisplayPressed() {
    }

    // One that is connected while the desktop is there counts, too.
    private final InputManager.InputDeviceListener devices = new InputManager.InputDeviceListener() {
        @Override
        public void onInputDeviceAdded(int id) {
            matchCapture();
        }

        @Override
        public void onInputDeviceRemoved(int id) {
            matchCapture();
        }

        @Override
        public void onInputDeviceChanged(int id) {
            matchCapture();
        }
    };

    private static boolean hasMouse() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            // Once it is ours alone, a mouse is one with SOURCE_MOUSE_RELATIVE instead.
            if (d != null && !d.isVirtual() && (d.supportsSource(InputDevice.SOURCE_MOUSE) || d.supportsSource(InputDevice.SOURCE_MOUSE_RELATIVE) || d.supportsSource(InputDevice.SOURCE_TOUCHPAD))) return true;
        }
        return false;
    }



    /** Game controllers are for Windows, but for while a menu of the app is open, which they can walk through. */
    private Gamepads gamepads() {
        return panel != null && panel.isShown() && bar.getVisibility() != View.VISIBLE ? session.gamepads() : null;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (bar != null && bar.getVisibility() == View.VISIBLE && e.isFromSource(InputDevice.SOURCE_JOYSTICK)
                && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            int hat = (y < -0.5f ? 1 : 0) | (y > 0.5f ? 2 : 0) | (x < -0.5f ? 4 : 0) | (x > 0.5f ? 8 : 0);
            int fresh = hat & ~padHat;
            padHat = hat;
            final long now = SystemClock.uptimeMillis();
            if (fresh != 0 && now - padKeyAt > 150) {
                int key = (fresh & 1) != 0 ? KeyEvent.KEYCODE_DPAD_UP : (fresh & 2) != 0 ? KeyEvent.KEYCODE_DPAD_DOWN
                        : (fresh & 4) != 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
                menuPadKey(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD));
                menuPadKey(new KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD));
            }
            return true;
        }
        Gamepads pads = gamepads();
        return (pads != null && pads.motion(e)) || super.dispatchGenericMotionEvent(e);
    }

    private static final int KEY_ESC = 1;  // Linux' number of the key
    private long escaped;                  // when Esc was last pressed or let go on a keyboard

    /** Whether Back is only the Esc of a keyboard, which Windows got already. */
    protected boolean backIsEscape() {
        return SystemClock.uptimeMillis() - escaped < 300;
    }

    /** What is typed on a keyboard is for Windows, also when a button had the focus or nothing had. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (PanelView.fromKeyboard(e) && e.getScanCode() == KEY_ESC) {
            // Some phones make Back of it, or send Back as well.
            escaped = SystemClock.uptimeMillis();
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK)
                e = new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), KeyEvent.KEYCODE_ESCAPE, e.getRepeatCount(), e.getMetaState(),
                        e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
        }
        final boolean pad = Gamepads.from(e);
        if (bar != null && bar.getVisibility() == View.VISIBLE && pad) return menuPadKey(e);
        if (pad && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && panel != null && panel.isShown()
                && (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_MODE || e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_SELECT)) {
            showBar(true);
            return true;
        }
        Gamepads pads = gamepads();
        if (pads != null && pads.key(e)) return true;
        if (panel != null && panel.isShown() && !panel.hasFocus() && bar.getVisibility() != View.VISIBLE && PanelView.fromKeyboard(e))
            panel.requestFocus();
        return super.dispatchKeyEvent(e);
    }

    /** Win, Alt+Tab and the like come to Windows, where Android can leave them to an app (from 17 on). */
    private void captureKeys() {
        if (Build.VERSION.SDK_INT < 37) return;
        WindowManager.LayoutParams at = getWindow().getAttributes();
        at.setKeyboardCaptureEnabled(true);
        getWindow().setAttributes(at);
    }

    protected static final String PREF_DISPLAY_SCALE = "display_scale_percent";
    protected static final String PREF_SMOOTH_ZOOM = "display_smooth_zoom";
    protected static final String PREF_SCREEN_MODE = "display_screen_mode";
    protected static final String PREF_RES_SCALE = "display_res_percent";
    protected static final String PREF_RES_W = "display_res_w";
    protected static final String PREF_RES_H = "display_res_h";
    protected static final int MIN_SCALE_PERCENT = 100;
    protected static final int MAX_SCALE_PERCENT = 350;
    /** Saved display scale percent (0 = Auto, or 100..350). */
    protected int savedDisplayScale() {
        int pct = getSharedPreferences("app", MODE_PRIVATE).getInt(PREF_DISPLAY_SCALE, 0);
        if (pct <= 0) return 0;
        return Math.max(MIN_SCALE_PERCENT, Math.min(MAX_SCALE_PERCENT, pct));
    }

    /** How the picture is fitted: Fit, Fill, Stretch, or 1:1. The old stretch switch migrates to Stretch. */
    protected int savedScreenMode() {
        int mode = displayValue(PREF_SCREEN_MODE, -1);
        if (mode >= PanelView.SCREEN_FIT && mode <= PanelView.SCREEN_PIXEL) return mode;
        return getSharedPreferences("app", MODE_PRIVATE).getBoolean("display_stretch", false)
                ? PanelView.SCREEN_STRETCH : PanelView.SCREEN_FIT;
    }

    protected boolean savedSmoothZoom() {
        return getSharedPreferences("app", MODE_PRIVATE).getBoolean(PREF_SMOOTH_ZOOM, !LowRam.is(this));
    }

    /** Whether two fingers zoom the picture. They scroll in any case. */
    protected boolean savedZoom() {
        return Controls.of(this).zoom();
    }

    /** Whether a three-finger tap toggles the menu bar. Disabled by default: a three-finger tap opens Start. */
    protected boolean savedThreeFingerMenu() {
        return Controls.of(this).threeFingerMenu();
    }

    protected boolean portrait() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    protected String displayProfile() {
        return portrait() ? "portrait " : "landscape ";
    }

    /** A display setting saved before profiles existed remains the fallback for both orientations. */
    protected int displayValue(String key, int fallback) {
        SharedPreferences prefs = getSharedPreferences("app", MODE_PRIVATE);
        return prefs.getInt(displayProfile() + key, prefs.getInt(key, fallback));
    }

    /** Saved render resolution percent (100 = Native, 75, 50, 35, 25, or 0 = Custom WxH). */
    protected int savedResScale() {
        int standard = LowRam.is(this) ? 75 : 100;  // a tight phone draws fewer pixels unless the user chose
        int r = displayValue(PREF_RES_SCALE, standard);
        if (r == 0 || r == 25 || r == 35 || r == 50 || r == 75 || r == 100) return r;
        return standard;
    }

    protected int savedCustomResW() {
        return Math.max(320, Math.min(4096, displayValue(PREF_RES_W, 1280)));
    }

    protected int savedCustomResH() {
        return Math.max(240, Math.min(4096, displayValue(PREF_RES_H, 720)));
    }

    /** How large Windows shows things: on a phone's screen about twice as large as on a monitor, so that they can be touched. */
    protected float scale() {
        if ((getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK) return 1;
        return Math.max(1, getResources().getDisplayMetrics().density / 1.4f);
    }

    /** Automatic DPI for this screen when no custom display scale is chosen. */
    protected int autoDpi() {
        if (Gpu.unfit()) return 96;  // the CPU draws everything: fewer pixels matter more than sharp ones
        if (isExternalOutputActive()) {
            int w = session != null ? session.external().rawWidth() : 0;
            if (w >= 3200) return 192;
            if (w >= 2400) return 120;
            return 96;
        }
        return Math.min(480, 24 * (int) (4 * scale() + 0.25f));
    }

    /** The DPI for the current display, including automatic scaling at reduced resolutions. */
    protected int configuredDpi() {
        int pct = savedDisplayScale();
        if (pct > 0) return Math.max(96, Math.min(480, Math.round(96f * pct / 100f)));
        int baseDpi = autoDpi();
        int res = savedResScale();
        if (res == 0) {
            int pw = (panel != null && panel.getWidth() > 0) ? panel.getWidth() : getResources().getDisplayMetrics().widthPixels;
            int ph = (panel != null && panel.getHeight() > 0) ? panel.getHeight() : getResources().getDisplayMetrics().heightPixels;
            float ratio = Math.min(1f, Math.min(savedCustomResW() / (float) Math.max(1, pw), savedCustomResH() / (float) Math.max(1, ph)));
            return Math.max(96, Math.min(480, Math.round(baseDpi * ratio)));
        }
        if (res < 100) return Math.max(96, Math.min(480, Math.round(baseDpi * res / 100f)));
        return baseDpi;
    }

    /** The DPI for Windows, in the steps it has itself, so that a pixel of its is one of the screen: text is sharp then. */
    protected int desktopDpi() {
        int running = session.dpi();
        if (running > 0) return running;
        Gpu.decide(this);
        return configuredDpi();
    }

    /** Windows' pixels for the panel. */
    protected int[] desktopSize() {
        if (panel == null) return new int[] {0, 0};
        int w = panel.getWidth(), h = panel.getHeight();
        if (w <= 0 || h <= 0) return new int[] {0, 0};
        int resPct = savedResScale();
        if (resPct == 0) resPct = 100;  // Custom WxH applies to the main desktop, not popped-out windows
        boolean custom = savedDisplayScale() > 0;
        if (custom) {
            int rw = Math.round(w * resPct / 100f), rh = Math.round(h * resPct / 100f);
            return new int[] {Math.max(320, rw), Math.max(240, rh)};
        }
        float each = Math.max(1, scale() * 96 / autoDpi());
        if (each < 1.2f) each = 1;  // things are a little larger or smaller, but sharp
        int rw = Math.round(w / each * resPct / 100f), rh = Math.round(h / each * resPct / 100f);
        return new int[] {Math.max(320, rw), Math.max(240, rh)};
    }

    /** The largest size of a shape such as 16:9 within another one, turned like that. A shape of 0:0 is any. */
    static int[] shaped(int w, int h, int across, int down) {
        if (across <= 0 || down <= 0 || w <= 0 || h <= 0) return new int[] {w, h};
        if (h > w) {  // upright
            int turned = across;
            across = down;
            down = turned;
        }
        if ((long) w * down > (long) h * across) w = Math.round(h * (float) across / down);
        else h = Math.round(w * (float) down / across);
        return new int[] {w, h};
    }

    /**
     * How far from the sides things have to stay, in Windows' pixels, so that the round corners of the screen do not
     * cut the clock, Start or a window's buttons. 0 on a screen, or in a part of it, that has none.
     */
    protected int edge() {
        WindowInsets in = panel.getRootWindowInsets();
        int[] size = desktopSize();
        if (in == null || size[0] <= 0) return 0;
        if (clear.left > 0 && clear.right > 0) return 0;  // the panel itself is already inside the corners
        double scale = Math.min(panel.getWidth() / (double) size[0], panel.getHeight() / (double) size[1]), r = Older.corner(in) / scale;
        // The lowest line of the clock is 8 pixels above the edge, and the taskbar leaves 12 beside it anyway, at 96 DPI.
        // Black bars around the desktop keep it from the corners, too.
        double beside = Math.max(0, panel.getWidth() / scale - size[0]) / 2, below = Math.max(0, panel.getHeight() / scale - size[1]) / 2;
        double unit = desktopDpi() / 96.0, up = Math.max(0, r - below - 8 * unit);
        return (int) Math.max(0, Math.ceil(r - Math.sqrt(r * r - up * up) - beside - 12 * unit));
    }

    // ---- The camera and Android's gesture bar ----

    private Insets clear = Insets.NONE;  // what the panel leaves free, if the user wants so
    private int beside;                  // and what it leaves free at the left and the right for another reason

    protected boolean staysClear() {
        return getSharedPreferences("app", MODE_PRIVATE).getBoolean("stay clear", false);
    }

    protected void keepClear(WindowInsets in) {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (in == null || !staysClear()) clear = Insets.NONE;
        else if (wide) clear = Older.landscapeEdges(in, dp(16), dp(28));
        else clear = Insets.max(Older.camera(in), Insets.of(0, 0, 0, Older.navigation(in)));
        sideCamera = wide && in != null ? Older.camera(in) : Insets.NONE;
        placeShortcuts(sideCamera);
        placePanel(beside);
    }

    private LinearLayout shortcuts;
    private View phoneControl;

    /** Use the space opposite a camera hole, only when there is room for three touch targets. */
    private void placeShortcuts(Insets cut) {
        if (shortcuts == null) return;
        if (desktopKeyboardShortcut != null) desktopKeyboardShortcut.setVisibility(keyboardControls() ? View.VISIBLE : View.GONE);
        boolean left = cut.right > 0 && cut.left == 0;
        boolean right = cut.left > 0 && cut.right == 0;
        if (clear.left < dp(36) || !(left || right) || keyboardShown || keyBarShown() || isExternalOutputActive()
                || bar.getVisibility() == View.VISIBLE || taskbarButton() == 0 || panel.getHeight() < dp(200)) {
            shortcuts.setVisibility(View.GONE);
            return;
        }
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) shortcuts.getLayoutParams();
        int gravity = (left ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL;
        if (p.width != clear.left || p.gravity != gravity) {
            p.width = clear.left;
            p.gravity = gravity;
            shortcuts.setLayoutParams(p);
        }
        boolean canProject = this instanceof MainActivity && panel.getHeight() >= dp(248)
                && ExternalOutput.externalDisplays(this).length > 0;
        phoneControl.setVisibility(canProject ? View.VISIBLE : View.GONE);
        shortcuts.setVisibility(View.VISIBLE);
    }

    private Insets sideCamera = Insets.NONE;

    private View shortcut(int icon, int label, Runnable action) {
        android.widget.ImageButton b = new android.widget.ImageButton(this, null, android.R.attr.borderlessButtonStyle);
        b.setImageResource(icon);
        b.setContentDescription(getString(label));
        b.setFocusable(false);
        b.setOnClickListener(v -> action.run());
        shortcuts.addView(b, new LinearLayout.LayoutParams(-1, dp(48)));
        return b;
    }

    /** Puts the panel where it is to be. False if it was there already. */
    protected boolean placePanel(int beside) {
        this.beside = beside;
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) panel.getLayoutParams();
        // The touchpad receives gestures through the transparent area of the controls.
        // Its hit area must reach both edges even when the phone desktop has safe margins.
        boolean pad = panel.isExternalTouchpad();
        int left = pad ? 0 : clear.left + beside, right = pad ? 0 : clear.right + beside;
        int top = pad ? 0 : clear.top, bottom = pad ? 0 : clear.bottom;
        if (Math.abs(at.leftMargin - left) <= 4 && Math.abs(at.rightMargin - right) <= 4 && at.topMargin == top && at.bottomMargin == bottom) return false;
        at.setMargins(left, top, right, bottom);
        // Later: this can be within a layout, as when the phone is turned, which would forget it.
        panel.post(() -> {
            if (panel == null) return;
            panel.setLayoutParams(at);
            panel.post(this::onSize);
        });
        return true;
    }

    // ---- The panel ----

    /** Shows Windows over the lock screen and turns the screen on when it is brought up. */
    private void showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        }
    }

    protected void showPanel() {
        showOverLockScreen();
        captureKeys();
        FrameLayout frame = new FrameLayout(this);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);  // the bar is at the left edge in every language
        frame.setBackgroundColor(Color.BLACK);
        panel = new PanelView(this);
        panel.setControls(keyboardControls(), mouseControls());
        panel.setPointerSize(pointerSize());
        panel.setSmoothWhenZoomed(savedSmoothZoom());
        panel.setScreenMode(savedScreenMode());
        panel.setZoomable(savedZoom());
        panel.setThreeFingerMenu(savedThreeFingerMenu());
        frame.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        addExternalBar(frame);
        shortcuts = new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.VERTICAL);
        shortcuts.setVisibility(View.GONE);
        shortcut(R.drawable.ic_menu_more, R.string.bar_handle, () -> showBar(true));
        desktopKeyboardShortcut = shortcut(R.drawable.ic_menu_keyboard, R.string.bar_keyboard, this::toggleKeyboardEntry);
        shortcut(R.drawable.ic_pc_key, R.string.bar_home_key, () -> panel.press(0x5B));
        phoneControl = shortcut(R.drawable.ic_menu_external, R.string.external_controls, this::onSwitchDisplayPressed);
        phoneControl.setVisibility(View.GONE);
        frame.addView(shortcuts, new FrameLayout.LayoutParams(-2, -2));
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            applySoftPane();
            if (r - l != or - ol || b - t != ob - ot) onSize();
        });

        bar = new FrameLayout(this);
        barPages = new LinearLayout(this);
        barPages.setOrientation(LinearLayout.VERTICAL);
        barPages.setPadding(dp(8), dp(52), dp(8), dp(8));  // room for the 48dp close button
        bar.setVisibility(View.GONE);
        ScrollView all = new ScrollView(this) {  // for a low screen
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(dp(330), MeasureSpec.getSize(w)), MeasureSpec.EXACTLY), h);
            }
        };
        barFrame = all;
        all.addView(barPages);
        bar.addView(all, new FrameLayout.LayoutParams(-2, -2));
        // Keep the close button attached to the corner when the menu scrolls.
        barClose = text("\u00D7", 23, getColor(R.color.ink));
        barClose.setGravity(Gravity.CENTER);
        barClose.setIncludeFontPadding(false);
        barClose.setFocusable(false);
        barClose.setContentDescription(getString(R.string.close));
        barClose.setOnClickListener(v -> showBar(false));
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.RIGHT);
        closeLp.topMargin = dp(2);
        closeLp.rightMargin = dp(2);
        bar.addView(barClose, closeLp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
        lp.setMargins(dp(24), dp(8), dp(6), dp(8));
        frame.addView(bar, lp);
        // The bar would cover a part of the desktop: a handle at the edge shows and hides it, by a tap or drawn out.
        handle = text("\u203A", 16, getColor(R.color.ink));
        handle.setGravity(Gravity.CENTER);
        colorBar();
        handle.setContentDescription(getString(R.string.bar_handle));
        handle.setOnClickListener(v -> showBar(bar.getVisibility() != View.VISIBLE));
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float from;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    from = e.getRawX();
                    handle.setAlpha(1);
                }
                if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) quietHandle();
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
                float way = e.getRawX() - from;
                if (Math.abs(way) < dp(12)) v.performClick();
                else showBar(way > 0);
                return true;
            }
        });
        frame.addView(handle, new FrameLayout.LayoutParams(dp(48), dp(56), Gravity.LEFT | Gravity.CENTER_VERTICAL));
        // Drawing it out is not Android's gesture to go back.
        handle.addOnLayoutChangeListener((v, l, t, right, b, ol, ot, oldRight, ob) ->
                v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, right - l, b - t))));
        quietHandle();
        panel.onTouched(() -> {
            if (bar.getVisibility() == View.VISIBLE) barLeft = SystemClock.uptimeMillis();
            showBar(false);
        });
        panel.onThreeFingerTap(() -> {
            if (bar.getVisibility() == View.VISIBLE) showBar(false);
            else if (SystemClock.uptimeMillis() - barLeft > 380) showBar(true);
        });

        soft = new SoftKeys(this, panel);
        frame.addView(soft, new FrameLayout.LayoutParams(-2, -2));
        keys = new KeyRow(this, panel);
        FrameLayout.LayoutParams kp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        frame.addView(keys, kp);
        keys.onShownChanged(this::keyBarChanged);

        addKeyboardButton(frame);

        MouseDock dock = new MouseDock(this, panel, this::mouseDockKeyboard);
        mouseDock = dock;
        dock.onPlaced(this::placeModeBar);
        frame.addView(dock, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP));
        frame.addOnLayoutChangeListener((v, l, t, right, b, ol, ot, oldRight, ob) -> {
            if (right - l == oldRight - ol && b - t == ob - ot) return;
            dock.post(dock::place);
            keyboardButton.post(() -> placeKeyboardButton());
            screenKeys.place();
            placeShortcuts(sideCamera);
        });
        dock.setVisibility(View.GONE);
        screenKeys = new ScreenKeys(frame, panel);
        modeBar = new ModeBar(this, panel, this::toggleMouseMode, this::toggleKeyboardEntry, () -> showBar(true));
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mp.bottomMargin = dp(10);
        frame.addView(modeBar, mp);
        modeBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeModeBar());

        panel.onKeyboard(height -> {
            if (!keyboardControls()) {
                if (height > 0) panel.showKeyboard(false);
                soft.close();
                keyboardShown = false;
                keys.off();
                placeShortcuts(sideCamera);
                if (panel.isExternalTouchpad()) matchExternalKeys();
                else {
                    matchKeyboardButton();
                    refreshMouseDock();
                }
                return 0;
            }
            if (height > 0 && !soft.hasFocus()) soft.close();
            keyboardShown = height > 0;
            keys.setKeyboard(height, clear.bottom);  // upright, the panel ends above Android's own bar
            placeShortcuts(sideCamera);
            if (panel.isExternalTouchpad()) matchExternalKeys();
            else {
                matchKeyboardButton();
                refreshMouseDock();
            }
            return 0;  // the compact bar lies over the desktop above Android's keyboard, as in RustDesk
        });
        panel.onMouseMode(this::refreshMouseDock);
        panel.onPointerSeen((x, y) -> {
            if (x + panel.getX() == pointerX && y + panel.getY() == pointerY) return;
            pointerX = x + panel.getX();
            pointerY = y + panel.getY();
            matchButtons();
        });
        restSoon();
        refreshMouseDock();

        frame.setOnApplyWindowInsetsListener((v, in) -> {
            // The camera can cover the bar even when Windows uses the whole screen. The handle stays at the edge, above the camera.
            Insets cam = Older.camera(in);
            bar.setTranslationX(cam.left);
            if (externalBar != null) {
                LinearLayout.LayoutParams elp = (LinearLayout.LayoutParams) externalTop.getLayoutParams();
                int corner = (int) Math.ceil(Older.corner(in) * .30);
                externalLeftInset = Math.max(Older.covered(in).left, corner);
                matchCastInset();
                int edge = Math.max(Math.max(cam.left, cam.right), corner);
                elp.setMargins(edge + dp(4), cam.top + dp(5), edge + dp(4), 0);
                externalTop.setLayoutParams(elp);
            }
            v.post(() -> {  // once the size is known
                handle.setTranslationY(besideCamera(in, v.getHeight()));
            });
            keepClear(in);
            return v.onApplyWindowInsets(in);
        });
        Older.wholeScreen(getWindow());
        setContentView(frame);
        Older.hideBars(getWindow());
        panel.requestFocus();
        matchAwake();
    }

    // ---- The buttons on the desktop: hidden, as the pointer, until the screen is touched, and see-through while the pointer is near ----

    private static final float KEYBOARD_BUTTON = .75f, SEE_THROUGH = .25f;
    private static final int REST_MS = 4000;
    private float pointerX = -1e6f, pointerY = -1e6f;
    private boolean resting, waking;
    private final Runnable rest = () -> {
        if (panel == null) return;  // the setup took its place
        resting = true;
        panel.hidePointer(true);
        matchButtons();
    };

    private void restSoon() {
        panel.removeCallbacks(rest);
        panel.postDelayed(rest, REST_MS);
    }

    private void matchButtons() {
        mouseDock.setAlpha(resting ? 0 : nearPointer(mouseDock) ? SEE_THROUGH : 1);
        if (!keyboardButton.isPressed()) keyboardButton.setAlpha(resting ? 0 : nearPointer(keyboardButton) ? SEE_THROUGH : KEYBOARD_BUTTON);
        if (modeBar != null) modeBar.setAlpha(resting ? 0 : 1);
    }

    private boolean nearPointer(View v) {
        return within(v, pointerX, pointerY, dp(24));
    }

    private static boolean within(View v, float x, float y, float around) {
        return x > v.getX() - around && x < v.getX() + v.getWidth() + around && y > v.getY() - around && y < v.getY() + v.getHeight() + around;
    }

    /** A touch shows the buttons. One on a button that was hidden does no more than that. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (panel == null || mouseDock == null) return super.dispatchTouchEvent(e);
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            waking = resting && (mouseDock.isShown() && within(mouseDock, e.getX(), e.getY(), 0)
                    || keyboardButton.isShown() && within(keyboardButton, e.getX(), e.getY(), 0)
                    || modeBar != null && modeBar.isShown() && within(modeBar, e.getX(), e.getY(), 0));
            resting = false;
            panel.hidePointer(false);
            panel.removeCallbacks(rest);
            matchButtons();
        } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) restSoon();
        return waking || super.dispatchTouchEvent(e);
    }

    // ---- The button for the keyboard ----

    private android.widget.ImageView keyboardButton;

    private boolean wantsKeyboardButton() {
        return Controls.of(this).keyboardButton();
    }

    /** Opens the keyboard, which then does not come by itself, and which Android's Back closes. For who wants it. It can be drawn to where it is not in the way. */
    private void addKeyboardButton(FrameLayout frame) {
        android.widget.ImageView b = new android.widget.ImageView(this);
        keyboardButton = b;
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setAlpha(KEYBOARD_BUTTON);
        b.setOnClickListener(v -> toggleKeyboardEntry());
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        b.setOnTouchListener(new View.OnTouchListener() {
            private float fromX, fromY, x, y;
            private boolean drawn;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        fromX = e.getRawX();
                        fromY = e.getRawY();
                        x = v.getX();
                        y = v.getY();
                        drawn = false;
                        v.setPressed(true);
                        v.setAlpha(1);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - fromX, dy = e.getRawY() - fromY;
                        if (!drawn && Math.hypot(dx, dy) < slop) break;
                        drawn = true;
                        float w = frame.getWidth() - v.getWidth(), h = frame.getHeight() - v.getHeight();
                        v.setX(Math.max(0, Math.min(w, x + dx)));
                        v.setY(Math.max(0, Math.min(h, y + dy)));
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        matchButtons();
                        if (drawn) Controls.of(PanelActivity.this).setKeyboardButtonPosition(
                                v.getX() / Math.max(1, frame.getWidth() - v.getWidth()),
                                v.getY() / Math.max(1, frame.getHeight() - v.getHeight()));
                        else if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                }
                return true;
            }
        });
        frame.addView(b, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.LEFT | Gravity.TOP));
        colorKeyboardButton();
        matchKeyboardButton();
    }

    private void colorKeyboardButton() {
        GradientDrawable back = new GradientDrawable();
        back.setColor(getColor(R.color.bar));
        back.setStroke(dp(1), getColor(R.color.dock_line));
        back.setCornerRadius(dp(12));
        keyboardButton.setBackground(back);
        android.graphics.drawable.Drawable d = getDrawable(R.drawable.ic_menu_keyboard).mutate();
        d.setTint(getColor(R.color.ink));
        keyboardButton.setImageDrawable(d);
        keyboardButton.setContentDescription(getString(R.string.bar_keyboard));
    }

    /** At the right, above the taskbar, until the user puts it elsewhere. */
    private void placeKeyboardButton() {
        if (keyboardButton == null) return;
        View frame = (View) keyboardButton.getParent();
        int w = frame.getWidth() - dp(48), h = frame.getHeight() - dp(48);
        if (w <= 0 || h <= 0) return;
        Controls controls = Controls.of(this);
        keyboardButton.setX(controls.hasKeyboardButtonX() ? controls.keyboardButtonX() * w : w - dp(10));
        keyboardButton.setY(controls.hasKeyboardButtonY() ? controls.keyboardButtonY() * h : h - dp(52));
    }

    private boolean softShown() {
        return soft != null && soft.getVisibility() == View.VISIBLE;
    }

    /** The one keyboard door in the menu and dock: whichever typing keyboard the user chose. */
    protected void toggleKeyboardEntry() {
        if (!keyboardControls()) return;
        if (prefersBuiltIn()) {
            if (soft != null) soft.toggle();
        } else if (panel != null) {
            panel.toggleKeyboard();
        }
    }

    /** The keyboard button of the mouse dock: the chosen keyboard on the desktop, or Android's in touchpad mode. */
    private void mouseDockKeyboard() {
        if (panel == null) return;
        if (panel.isExternalTouchpad()) panel.toggleKeyboard();
        else toggleKeyboardEntry();
    }

    void keyboardColors() {
        if (soft != null) soft.refreshTheme();
        if (externalKeys == null || panel == null || !panel.isExternalTouchpad()) return;
        boolean light = SoftKeys.light(this);
        externalKeys.colors(light);
        panel.touchpadColors(light);
        GradientDrawable bar = (GradientDrawable) externalTop.getBackground();
        bar.setColor(light ? 0xFFF1F1F1 : 0xFF151618);
        bar.setStroke(dp(1), light ? 0xFFCFCFCF : 0xFF2C2F33);
        externalStatus.setTextColor(light ? 0xFF525860 : 0xFFC2C6CC);
        externalResolution.setTextColor(light ? 0xFF17191C : 0xFFF2F3F5);
        for (TextView button : externalChips) {
            boolean accent = button.isSelected() || button == externalReturn;
            int ink = light && !accent ? 0xFF1A1C20 : Color.WHITE;
            button.setTextColor(ink);
            button.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(ink));
            GradientDrawable bg = (GradientDrawable) button.getBackground();
            bg.setColor(accent ? (button == externalReturn ? 0xFF2A2D32 : 0xFF1A1C20)
                    : light ? 0xFFE3E5E8 : 0xFF2A2D32);
        }
    }

    void softChanged() {
        if (keys != null) keys.setSoft(softShown());
        if (panel.isExternalTouchpad() && externalKeys != null) {
            matchExternalKeys();
            return;
        }
        matchKeyboardButton();
        refreshMouseDock();
    }

    private int softPaneTop;

    /** The built-in keyboard asks for its own pane at the bottom instead of lying over Windows. */
    void softKeyboardPaneTop(int top) {
        softPaneTop = Math.max(0, top);
        applySoftPane();
    }

    private void applySoftPane() {
        if (panel == null) return;
        if (softPaneTop <= 0 || panel.getHeight() <= 0) {
            panel.setKeyboardPane(0);
            return;
        }
        // SoftKeys is laid out to the same bounds as the panel, so its top is already in panel coordinates.
        int localTop = Math.max(0, Math.min(panel.getHeight(), softPaneTop));
        panel.setKeyboardPane(panel.getHeight() - localTop);
    }

    private void matchKeyboardButton() {
        if (panel == null) return;
        boolean on = keyboardControls();
        panel.keyboardOnlyAsked(!on || wantsKeyboardButton() || softShown());
        if (keyboardButton != null) keyboardButton.setVisibility(on && !externalKeysShown() && wantsKeyboardButton() && !keyboardShown && !softShown() && !keyBarShown() ? View.VISIBLE : View.GONE);
    }

    private boolean prefersBuiltIn() {
        return Controls.of(this).preferredBuiltIn();
    }

    private boolean backOpensKeyboard() {
        return Controls.of(this).keyboardBack();
    }

    /** Whether Back was for the keyboard: for who wants no button on the screen. With a keyboard of their own it leaves the app as ever. */
    protected boolean backForKeyboard() {
        if (softShown()) {
            soft.close();
            return true;
        }
        if (!keyboardControls()) return false;
        if (panel == null || !panel.isShown() || link() == null || !backOpensKeyboard()) return false;
        Configuration c = getResources().getConfiguration();
        if (c.keyboard == Configuration.KEYBOARD_QWERTY && c.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO) return false;
        panel.showKeyboard(!keyboardShown);  // an open keyboard mostly takes Back for itself
        return true;
    }

    /** How far the handle goes from the middle of the left edge, so that the camera is not on it. */
    private float besideCamera(WindowInsets in, int height) {
        android.view.DisplayCutout cut = in.getDisplayCutout();
        if (cut == null || height == 0) return 0;
        android.graphics.Rect hole = cut.getBoundingRectLeft();
        int half = dp(28), gap = dp(8), middle = height / 2;
        if (hole.isEmpty() || hole.bottom + gap < middle - half || hole.top - gap > middle + half) return 0;
        int above = hole.top - gap - half;
        return (above >= half ? above : hole.bottom + gap + half) - middle;
    }

    // ---- External display touchpad control bar ----

    private void addExternalBar(FrameLayout frame) {
        externalChips.clear();
        LinearLayout top = externalTop = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setClickable(true);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE617191C);
        bg.setStroke(dp(1), 0xFF2E3238);
        bg.setCornerRadius(dp(14));
        top.setBackground(bg);

        LinearLayout left = new LinearLayout(this);
        left.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout right = new LinearLayout(this);
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout info = new LinearLayout(this);
        info.setGravity(Gravity.CENTER);
        top.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(info, new LinearLayout.LayoutParams(0, -2, .52f));
        top.addView(right, new LinearLayout.LayoutParams(0, -2, 1));

        externalKeysButton = externalChip(getString(R.string.external_keys), R.drawable.ic_menu_keys, () -> chooseLeft(false));
        externalSoftButton = externalChip(getString(R.string.external_soft), R.drawable.ic_menu_keyboard, () -> chooseLeft(true));
        left.addView(externalKeysButton);
        left.addView(externalSoftButton);
        externalImeButton = externalChip("IME", R.drawable.ic_menu_language, () -> {
            soft.close();
            panel.showKeyboard(!keyboardShown);
        });
        externalImeButton.setContentDescription(getString(R.string.bar_keyboard));
        left.addView(externalImeButton);
        externalReturn = externalChip(getString(R.string.external_return_short), R.drawable.ic_external_phone, this::onSwitchDisplayPressed);
        left.addView(externalReturn);
        TextView menu = externalChip("", R.drawable.ic_external_menu, () -> showBar(bar.getVisibility() != View.VISIBLE));
        menu.setContentDescription(getString(R.string.bar_handle));
        left.addView(menu, 0);

        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(4), 0, dp(4), 0);
        externalStatus = text("", 10, 0xFFC2C6CC);
        externalStatus.setSingleLine(true);
        externalStatus.setHorizontallyScrolling(false);
        externalStatus.setGravity(Gravity.CENTER);
        externalStatus.setIncludeFontPadding(false);
        externalStatus.setAutoSizeTextTypeUniformWithConfiguration(8, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        externalStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(externalStatus, new LinearLayout.LayoutParams(-1, dp(14)));
        externalResolution = text("", 11, 0xFFF2F3F5);
        externalResolution.setGravity(Gravity.CENTER);
        externalResolution.setSingleLine(true);
        externalResolution.setIncludeFontPadding(false);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFFB8BDC4);
        dot.setBounds(0, 0, dp(6), dp(6));
        externalResolution.setCompoundDrawablePadding(dp(4));
        externalResolution.setCompoundDrawables(dot, null, null, null);
        info.addView(externalResolution, new LinearLayout.LayoutParams(-2, dp(14)));

        externalGrip = externalChip("", 0, null);
        externalGrip.setPadding(dp(3), dp(4), dp(3), dp(4));
        externalGrip.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_external_resize, 0, 0, 0);
        externalGrip.setContentDescription(getString(R.string.external_resize));
        externalGrip.setOnTouchListener((v, event) -> externalKeys != null && externalKeys.resize(v, event));
        right.addView(externalGrip);
        externalPadButton = externalChip(getString(R.string.external_pad), R.drawable.ic_external_pad, () -> chooseRight(false));
        externalNumButton = externalChip(getString(R.string.external_num), R.drawable.ic_external_num, () -> chooseRight(true));
        right.addView(externalPadButton);
        right.addView(externalNumButton);
        externalHideButton = externalChip("", 0, () -> {
            rightHidden = !rightHidden;
            matchExternalKeys();
        });
        right.addView(externalHideButton);
        top.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            boolean narrow = r - l < dp(674);
            if (compactExternal != narrow) {
                compactExternal = narrow;
                v.post(this::matchExternalKeys);
            }
        });

        externalKeys = null;
        externalBar = new LinearLayout(this);
        externalBar.setOrientation(LinearLayout.VERTICAL);
        externalBar.setVisibility(View.GONE);
        externalBar.addView(top, new LinearLayout.LayoutParams(-1, -2));
        frame.addView(externalBar, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP));
    }

    private void setChipIcon(TextView button, int icon) {
        android.graphics.drawable.Drawable d = getDrawable(icon);
        d.setBounds(0, 0, dp(16), dp(16));
        button.setCompoundDrawables(d, null, null, null);
    }

    private TextView externalChip(String label, int icon, Runnable action) {
        TextView b = text(label, 11, Color.WHITE);
        b.setCompoundDrawablePadding(label.isEmpty() && icon != 0 ? 0 : dp(3));
        if (icon != 0) setChipIcon(b, icon);
        b.setSingleLine(true);
        b.setPadding(dp(4), dp(8), dp(4), dp(8));
        b.setGravity(Gravity.CENTER);
        b.setFocusable(false);
        GradientDrawable bg = new GradientDrawable();
        externalChips.add(b);
        bg.setCornerRadius(dp(9));
        b.setBackground(bg);
        if (action != null) b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(3);
        b.setLayoutParams(lp);
        return b;
    }

    protected void updateExternalUi(boolean active, String name, int w, int h) {
        if (panel == null) return;
        if (active && !panel.isExternalTouchpad()) {
            wantsExternalKeys = true;
            if (externalKeys == null) {
                externalKeys = new ExternalKeyboard(this, panel);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1);
                lp.topMargin = dp(4);
                externalBar.addView(externalKeys, lp);
                matchCastInset();
            }
            useSoft = useNumbers = rightHidden = false;
            if (soft != null) soft.close();
            panel.showKeyboard(false);
        }
        panel.setExternalTouchpad(active, name, w, h, session.external());
        placePanel(beside);
        if (externalBar != null) {
            externalBar.setVisibility(active ? View.VISIBLE : View.GONE);
            if (active && externalStatus != null) {
                String label = (name != null && !name.isEmpty()) ? name : getString(R.string.bar_external);
                externalStatus.setText(label);
                externalResolution.setVisibility(w > 0 && h > 0 ? View.VISIBLE : View.GONE);
                externalResolution.setText(w + " \u00D7 " + h);
            }
        }
        matchAwake();
        matchCapture();
        matchExternalKeys();
    }

    void matchCastInset() {
        if (externalKeys != null) externalKeys.setLeftInset(externalLeftInset);
    }

    private boolean externalKeysShown() {
        return externalKeys != null && externalKeys.getVisibility() == View.VISIBLE;
    }

    private void chooseLeft(boolean softKeys) {
        if (compactExternal && externalKeysShown()) softKeys = !useSoft;
        wantsExternalKeys = compactExternal || !externalKeysShown() || useSoft != softKeys;
        useSoft = softKeys;
        if (wantsExternalKeys) {
            soft.close();
            panel.showKeyboard(false);
        }
        matchExternalKeys();
    }

    private void chooseRight(boolean num) {
        if (compactExternal && !rightHidden) num = !useNumbers;
        useNumbers = num;
        rightHidden = false;
        if (!externalKeysShown()) {
            wantsExternalKeys = true;
            soft.close();
            panel.showKeyboard(false);
        }
        matchExternalKeys();
    }

    private void markChoice(TextView button, boolean active, boolean visible) {
        button.setVisibility(visible ? View.VISIBLE : View.GONE);
        button.setSelected(active);
    }

    private void matchExternalKeys() {
        if (panel == null || externalKeys == null) return;
        boolean keysOk = keyboardControls();
        boolean show = panel.isExternalTouchpad() && keysOk && wantsExternalKeys && !keyboardShown && !softShown() && !keyBarShown();
        if (!show) externalKeys.release();
        externalKeys.setVisibility(show ? View.VISIBLE : View.GONE);
        externalKeys.showSoft(show && useSoft);
        externalKeys.showNumbers(useNumbers);
        externalKeys.showRight(!rightHidden);
        markChoice(externalKeysButton, show && !useSoft, keysOk && (!compactExternal || !useSoft));
        markChoice(externalSoftButton, show && useSoft, keysOk && (!compactExternal || useSoft));
        markChoice(externalPadButton, !rightHidden && !useNumbers, !compactExternal || !useNumbers);
        markChoice(externalNumButton, !rightHidden && useNumbers, !compactExternal || useNumbers);
        externalImeButton.setVisibility(keysOk && !compactExternal ? View.VISIBLE : View.GONE);
        externalGrip.setVisibility(show && !rightHidden ? View.VISIBLE : View.GONE);
        externalHideButton.setVisibility(show ? View.VISIBLE : View.GONE);
        setChipIcon(externalHideButton, rightHidden ? R.drawable.ic_external_show : R.drawable.ic_external_hide);
        externalHideButton.setText(rightHidden ? R.string.external_expand : R.string.external_hide);
        panel.setSplitTouchpad(show);
        keyboardColors();
        matchKeyboardButton();
        matchHandle();
        refreshMouseDock();
    }

    /** On the desktop the taskbar's button opens the bar, and the handle is there only while that cannot be reached. */
    void matchHandle() {
        placeShortcuts(sideCamera);
        if (handle != null) handle.setVisibility(!externalKeysShown() && (isExternalOutputActive() || (taskbarButton() == 0 && !starting())) ? View.VISIBLE : View.GONE);
    }

    /** The taskbar will be there in a moment. */
    protected boolean starting() {
        return false;
    }

    /** See Session.menuButton. */
    protected int taskbarButton() {
        return 0;
    }

    /** The key bar came or went: the floating controls make room for it, as they do for Android's keyboard. */
    private void keyBarChanged() {
        if (panel == null) return;
        placeShortcuts(sideCamera);
        if (panel.isExternalTouchpad() && externalKeys != null) matchExternalKeys();
        matchKeyboardButton();
        refreshMouseDock();
    }

    private boolean keyBarShown() {
        return keys != null && keys.shown();
    }

    /** Hardly to be seen, once the user knows it: the taskbar has a button for the bar too. */
    private void quietHandle() {
        handle.setAlpha(Controls.of(this).knowsBar() ? .4f : 1);
    }

    private long barLeft;  // when a touch beside the bar hid it
    private View hint;

    protected void showBar(boolean on) {
        if (on && soft != null) soft.close();
        if (on && externalKeys != null) externalKeys.release();
        if (keys != null) keys.setMenu(on);
        if (on) showHome();
        if (!on) clearMenuShown();
        padHat = 0;
        bar.setVisibility(on ? View.VISIBLE : View.GONE);
        refreshMouseDock();  // it would lie on the bar
        matchCapture();
        if (on) {
            handle.setAlpha(1);
            selectMenu(menuAt < 0 ? 0 : menuAt);
        } else {
            quietHandle();
            menuAt = -1;
        }
        matchHandle();
        if (!on) return;
        if (hint != null) ((ViewGroup) hint.getParent()).removeView(hint);
        hint = null;
        Controls.of(this).setKnowsBar(true);
    }

    /** The taskbar's button for the bar was tapped. That touch has hidden it if it was there. */
    void menuAsked() {
        if (panel != null && SystemClock.uptimeMillis() - barLeft > 1000) showBar(true);
    }

    /** Starts a program of Windows, with its arguments after tabs. */
    void launch(String program) {
        Link l = session.link();
        if (l != null) l.start(program);
    }

    /** A 32-bit program was started, and Windows' part for them is not there: what that means, and what may help. */
    void wrongProcessor(String program) {
        if (isFinishing()) return;
        if (Programs32.working()) {  // it says how far that is
            Programs32.show(this);
            return;
        }
        int sep = Math.max(program.lastIndexOf('\\'), program.lastIndexOf('/'));
        String shown = sep >= 0 ? program.substring(sep + 1) : program;
        boolean hasPath = program.length() > 3 && program.charAt(1) == ':' && (program.charAt(2) == '\\' || program.charAt(2) == '/');
        AlertDialog.Builder d = new AlertDialog.Builder(this).setTitle(R.string.x86_title).setMessage(getString(R.string.x86_about, shown))
                .setNegativeButton(R.string.close, null);
        if (hasPath) d.setPositiveButton(R.string.x86_unpack, (dlg, which) -> Programs.unpack(this, session.kernel.root(), program));
        if (Programs32.missing(session.kernel)) d.setNeutralButton(R.string.add32_add, (dlg, which) -> Programs32.show(this));
        d.show();
    }

    /** A program could not start without this file, and would otherwise end without a word. */
    void missingFile(String program, String file) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(R.string.missing_title).setMessage(getString(R.string.missing_about, program, file))
                .setNegativeButton(R.string.close, null).show();
    }

    /** Says where the bar is, until the user has opened it once. */
    protected void showHint() {
        if (panel == null || hint != null || Controls.of(this).knowsBar()) return;
        TextView t = text(getString(R.string.bar_hint), 14, Color.WHITE);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.tile));
        bg.setCornerRadius(dp(10));
        t.setBackground(bg);
        t.setOnClickListener(v -> showBar(true));
        FrameLayout.LayoutParams at;
        if (taskbarButton() > 0) {  // above the button
            at = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.BOTTOM);
            at.leftMargin = Math.max(dp(8), panel.getWidth() * taskbarButton() / 1000 - dp(24));
            at.bottomMargin = dp(60);
        } else {
            at = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL);
            at.leftMargin = dp(28);
            t.setTranslationY(handle.getTranslationY());
        }
        ((ViewGroup) panel.getParent()).addView(t, at);
        hint = t;
        main.postDelayed(() -> t.setVisibility(View.GONE), 15000);
    }

    // ---- The screen stays on ----

    /** Only while this is in front, so the phone's own setting stays as it is. */
    void matchAwake() {
        if (panel == null) return;  // the setup looks after it itself
        // While projecting to an external display, let the phone screen turn off normally; the external Presentation stays awake.
        if (session.awake() && !isExternalOutputActive()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (awakeButton != null) awakeButton.setText(session.wantsAwake() ? "\u2713 " + getString(R.string.bar_awake) : getString(R.string.bar_awake));
    }

    private TextView awakeButton;

    protected void addAwakeButton() {
        awakeButton = barTile(R.string.bar_awake, R.drawable.ic_menu_awake, () -> {
            session.wantAwake(!session.wantsAwake());
            Toast.makeText(this, session.wantsAwake() ? R.string.awake_on : R.string.awake_off, Toast.LENGTH_LONG).show();
        });
        matchAwake();
    }

    // ---- Master switches for the on-screen keyboard and mouse ----

    /** Whether the on-screen keyboard controls are on. Physical keyboards always work. */
    boolean keyboardControls() {
        return Controls.of(this).keyboardControls();
    }

    /** Whether the on-screen mouse controls are on. Physical mice always work. */
    boolean mouseControls() {
        return Controls.of(this).mouseControls();
    }

    private void setControls(boolean keyboard, boolean mouse) {
        Controls.of(this).setControls(keyboard, mouse);
        if (panel != null) panel.setControls(keyboard, mouse);
        applyControls();
        if (bar != null) makeBar();
    }

    /** Shows and hides what the two switches govern, at once. */
    private void applyControls() {
        boolean kb = keyboardControls();
        if (!kb) {
            if (soft != null) soft.close();
            if (panel != null) panel.showKeyboard(false);
            if (keys != null) keys.off();
            keyboardShown = false;
            if (externalKeys != null) externalKeys.release();
        }
        if (desktopKeyboardShortcut != null) desktopKeyboardShortcut.setVisibility(kb ? View.VISIBLE : View.GONE);
        matchKeyboardButton();
        matchExternalKeys();
        matchScreenKeys();
        refreshMouseDock();
        placeShortcuts(sideCamera);
    }

    /** The two master switches, on the bar's last page. They stay there off too, to be turned on again. */
    protected void addControlSwitches() {
        TextView kb = barButton(R.string.controls_keyboard, R.drawable.ic_menu_keyboard, () -> setControls(!keyboardControls(), mouseControls()));
        kb.setText((keyboardControls() ? "\u2713 " : "") + getString(R.string.controls_keyboard));
        TextView mouse = barButton(R.string.controls_mouse, R.drawable.ic_menu_mouse, () -> setControls(keyboardControls(), !mouseControls()));
        mouse.setText((mouseControls() ? "\u2713 " : "") + getString(R.string.controls_mouse));
        barButton(R.string.controls_reset, R.drawable.ic_menu_again, this::resetControls);
    }

    /** Puts the touch controls back as a fresh install has them, without touching display or Windows settings. */
    protected void resetControls() {
        Controls c = Controls.of(this);
        c.reset();
        if (session != null) session.setCamera(c.cameraFront(), c.cameraTorch());
        if (panel != null) {
            panel.setControls(true, true);
            if (panel.mouseMode()) panel.toggleMouse();
            panel.setZoomable(true);
            panel.setThreeFingerMenu(false);
            panel.setPointerSize(100);
            panel.showKeyboard(false);
        }
        if (soft != null) {
            soft.close();
            soft.reloadFromControls();
        }
        if (screenKeys != null) screenKeys.read();
        if (mouseDock != null) mouseDock.reload();
        if (externalKeys != null) externalKeys.reload();
        keyboardShown = false;
        if (keys != null) keys.off();
        if (session != null) session.external().syncSettings();
        applyControls();
        matchKeyboardButton();
        placeKeyboardButton();
        if (bar != null) makeBar();
        Toast.makeText(this, R.string.controls_reset_done, Toast.LENGTH_LONG).show();
    }

    /** The bar's mouse button: touches become a trackpad with a pointer, or the desktop is touched directly. */
    protected void toggleMouseMode() {
        if (panel == null || !mouseControls()) return;
        panel.toggleMouse();
        refreshMouseDock();
    }

    private void refreshMouseDock() {
        if (mouseDock == null || panel == null) return;
        matchScreenKeys();
        boolean mouse = mouseControls();
        mouseDock.setVisibility(mouse && !externalKeysShown() && panel.mouseMode() && wantsDock() && !keyboardShown && !softShown() && !keyBarShown() && bar.getVisibility() != View.VISIBLE ? View.VISIBLE : View.GONE);
        matchModeBar();
        if (dockButton == null) return;
        dockButton.setVisibility(mouse && panel.mouseMode() ? View.VISIBLE : View.GONE);
        if (pointerButton != null) {
            pointerButton.setVisibility(mouse && panel.mouseMode() ? View.VISIBLE : View.GONE);
            pointerButton.setText(getString(R.string.pointer_size, pointerSize()));
        }
        dockButton.setText(wantsDock() ? "\u2713 " + getString(R.string.mouse_dock) : getString(R.string.mouse_dock));
    }

    /** The floating bar of input modes, like RustDesk's lower toolbar: Touch, Mouse, keyboard and menu. */
    private void matchModeBar() {
        if (modeBar == null || panel == null) return;
        boolean keyboard = keyboardControls(), mouse = mouseControls();
        modeBar.setControls(keyboard, mouse);
        boolean show = (keyboard || mouse) && !externalKeysShown() && !panel.isExternalTouchpad() && !isExternalOutputActive()
                && !keyboardShown && !softShown() && !keyBarShown() && bar.getVisibility() != View.VISIBLE
                && panel.getHeight() >= dp(200);
        int want = show ? View.VISIBLE : View.GONE;
        if (modeBar.getVisibility() != want) modeBar.setVisibility(want);
        modeBar.refresh();
        if (show) {
            modeBar.post(this::placeModeBar);
            matchButtons();
        } else {
            modeBar.setTranslationY(0);
        }
    }

    /** Keeps the mode bar above the mouse dock when they would lie on each other. */
    private void placeModeBar() {
        if (modeBar == null || modeBar.getParent() == null) return;
        modeBar.setTranslationY(0);
        if (modeBar.getVisibility() != View.VISIBLE || modeBar.getWidth() == 0 || mouseDock == null
                || mouseDock.getVisibility() != View.VISIBLE || mouseDock.getWidth() == 0) return;
        float gap = dp(6);
        float ml = modeBar.getX(), mr = ml + modeBar.getWidth(), mt = modeBar.getY(), mb = mt + modeBar.getHeight();
        float dl = mouseDock.getX(), dr = dl + mouseDock.getWidth(), dt = mouseDock.getY(), db = dt + mouseDock.getHeight();
        if (ml < dr && mr > dl && db > mt - gap && dt < mb + gap) modeBar.setTranslationY(-(db + gap - mt));
    }

    private TextView dockButton, screenKeysButton;

    private void matchScreenKeys() {
        if (screenKeys == null) return;  // the bar is made first
        screenKeys.match(keyboardControls() && !externalKeysShown() && !keyboardShown && !softShown() && !keyBarShown() && bar.getVisibility() != View.VISIBLE);
        if (screenKeysButton != null) screenKeysButton.setText(screenKeys.wanted() ? "\u2713 " + getString(R.string.screen_keys) : getString(R.string.screen_keys));
    }

    /** Single keys on the desktop, with or without the virtual mouse. */
    protected void addScreenKeysButton() {
        screenKeysButton = null;
        if (keyboardControls()) screenKeysButton = barButton(R.string.screen_keys, R.drawable.ic_menu_keys, () -> screenKeys.choose(this, this::matchScreenKeys));
        matchScreenKeys();
    }

    private boolean wantsDock() {
        return Controls.of(this).dockShown();
    }

    /** Shows or hides the buttons of the virtual mouse, whose gestures do without them. It is there while that mouse is on. */
    protected void addDockButton() {
        dockButton = null;
        pointerButton = null;
        if (mouseControls()) {
            dockButton = barButton(R.string.mouse_dock, R.drawable.ic_menu_dock, () -> {
                boolean on = !wantsDock();
                Controls.of(this).setDockShown(on);
                refreshMouseDock();
                if (!on) Toast.makeText(this, R.string.mouse_dock_off, Toast.LENGTH_LONG).show();
            });
            // The pointer's size, one after the other.
            pointerButton = barButton(R.string.pointer_size, R.drawable.ic_menu_mouse, () -> {
                int now = pointerSize(), next = now == 100 ? 75 : now == 75 ? 50 : now == 50 ? 150 : 100;
                Controls.of(this).setPointerSize(next);
                if (panel != null) panel.setPointerSize(next);
                session.external().syncSettings();
                refreshMouseDock();
            });
        }
        refreshMouseDock();
    }

    private TextView pointerButton;

    private int pointerSize() {
        return Controls.of(this).pointerSize();
    }

    // ---- What the session tells us (on the link's thread) ----

    @Override
    public void onFrame(Bitmap frame) {
        PanelView p = panel;
        if (p != null) p.show(frame);
    }

    @Override
    public void onCaret(Rect caret, Rect window) {
        main.post(() -> {
            if (panel != null) panel.setCaret(caret, window);
        });
    }

    @Override
    public void onTouchKind(boolean drags, int x, int y) {
        main.post(() -> {
            if (panel != null) panel.setTouchKind(drags, x, y);
        });
    }

    @Override
    public void onPointerShape(int shape) {
        main.post(() -> {
            if (panel != null) panel.setPointerShape(shape);
        });
    }

    @Override
    public void onCursor(int x, int y, int buttons) {
        main.post(() -> {
            if (panel != null) panel.setCursor(x, y, buttons);
        });
    }

    @Override
    public void onCursorClip(Rect clip) {
        main.post(() -> {
            if (panel != null) panel.setCursorClip(clip);
        });
    }

    @Override
    public void onPointerHeld(boolean held) {
        main.post(() -> {
            if (this.held == held) return;
            this.held = held;
            matchCapture();
        });
    }

    void askForMicrophone() {
        if (!isDestroyed() && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
    }

    void askForCamera() {
        if (!isDestroyed() && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {Manifest.permission.CAMERA}, 2);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == 1) {
            if (soft != null) soft.micPermission(granted);
            return;
        }
        if (requestCode != 2) return;
        SessionService s = SessionService.instance();
        if (s != null) s.cameraAsked();
        if (!granted) Toast.makeText(this, R.string.camera_denied, Toast.LENGTH_LONG).show();
    }

    // ---- Small view helpers ----

    /** The loudness of Windows programs on the phone: 0 to 200%, 100% being the normal level. */
    private void showVolumeDialog() {
        final int start = session.volume();
        final int[] chosen = {start};
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        Context dlgCtx = builder.getContext();
        LinearLayout root = new LinearLayout(dlgCtx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(12), pad, dp(8));

        TextView value = new TextView(dlgCtx);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        root.addView(value);

        SeekBar slider = new SeekBar(dlgCtx);
        slider.setMax(Session.VOLUME_MAX);
        slider.setProgress(start);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(8);
        slp.bottomMargin = dp(8);
        root.addView(slider, slp);

        TextView hint = new TextView(dlgCtx);
        hint.setText(R.string.volume_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setAlpha(0.75f);
        root.addView(hint);

        value.setText(getString(R.string.volume_value, start));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                chosen[0] = progress;
                value.setText(getString(R.string.volume_value, progress));
                if (fromUser) session.setVolume(progress);  // heard at once while sliding
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) { }

            @Override
            public void onStopTrackingTouch(SeekBar bar) { }
        });

        builder.setTitle(R.string.volume_title).setView(root)
                .setNegativeButton(R.string.cancel, (d, w) -> session.setVolume(start))
                .setPositiveButton(android.R.string.ok, (d, w) -> session.setVolume(chosen[0]))
                .setOnCancelListener(d -> session.setVolume(start))
                .show();
    }

    protected void showLog() {
        StringBuilder sb = new StringBuilder();
        File log = session.kernel.log();
        try (FileInputStream in = new FileInputStream(log)) {
            long skip = Math.max(0, log.length() - 16384);
            in.skip(skip);
            sb.append(Link.readAll(in));
        } catch (IOException e) {
            sb.append(e.getMessage());
        }
        TextView t = text(sb.toString(), 11, getColor(R.color.log_ink));
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(getColor(R.color.back));
        s.addView(t);
        new AlertDialog.Builder(this).setTitle(R.string.log_title).setView(s)
                .setNeutralButton(R.string.help_report, (d, w) -> Report.show(this))
                .setPositiveButton(R.string.close, null).show();
    }

    /** Windows did not start, or ended. `again` is null where there is nothing to try. */
    protected void showLost(int title, String why, Runnable again) {
        if (isDestroyed() || isFinishing()) return;
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(title).setMessage(why).setCancelable(false)
                .setNegativeButton(R.string.close, (d, w) -> finishAndRemoveTask());
        if (again != null) b.setPositiveButton(R.string.lost_again, (d, w) -> again.run());
        boolean killed = title == R.string.lost_title && session.kernel.wasKilled();
        AlertDialog d = b.setNeutralButton(killed ? R.string.kept_what : R.string.help_report, null).show();
        // What it opens is above it, and leads back to it.
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (killed) Kept.show(this);
            else Report.show(this);
        });
    }

    protected TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    /** On a bar page: a large icon in a colour of its own, as on a phone's home screen. Three are in a row. */
    protected TextView barTile(int label, int icon, Runnable r) {
        GradientDrawable back = new GradientDrawable();
        back.setColor(getColor(R.color.tile));
        back.setCornerRadius(dp(12));
        android.graphics.drawable.Drawable mark = getDrawable(icon).mutate();
        mark.setTint(getColor(R.color.tile_ink));
        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {back, mark});
        d.setLayerInset(1, dp(11), dp(11), dp(11), dp(11));
        d.setBounds(0, 0, dp(48), dp(48));
        TextView t = pressed(text(getString(label), 13, getColor(R.color.ink)), r);
        t.setCompoundDrawables(null, d, null, null);
        t.setCompoundDrawablePadding(dp(7));
        t.setPadding(dp(4), dp(10), dp(4), dp(8));
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout host = target != null ? target : front;
        if (tileRow == null || tileInRow >= 3) {
            tileRow = new LinearLayout(this);
            tileRow.setWeightSum(3);
            tileRow.setBaselineAligned(false);
            host.addView(tileRow, new LinearLayout.LayoutParams(-1, -2));
            tileInRow = 0;
        }
        tileRow.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        tileInRow++;
        registerMenu(t, r, null);
        return t;
    }

    /** On a group page, or the home page when no group is open. */
    protected TextView barButton(int label, int icon, Runnable r) {
        return barButton(getString(label), icon, r);
    }

    protected TextView barButton(String label, int icon, Runnable r) {
        return menuLine(label, icon, () -> {
            showBar(false);
            r.run();
        });
    }

    /** A line of a group that stays in the bar, such as opening another group. */
    protected TextView menuLine(int label, int icon, Runnable r) {
        return menuLine(getString(label), icon, r);
    }

    protected TextView menuLine(String label, int icon, Runnable r) {
        TextView t = line(label, icon, r);
        LinearLayout host = target != null ? target : front;
        host.addView(t);
        return t;
    }

    /** A labelled switch in a group. */
    protected android.widget.Switch switchRow(int label, boolean checked, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(12), 0, dp(8), 0);
        TextView name = text(getString(label), 14, getColor(R.color.ink));
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((button, on) -> onChange.accept(on));
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout host = target != null ? target : front;
        host.addView(row, new LinearLayout.LayoutParams(-1, -2));
        registerMenu(row, () -> {
            if (sw.isEnabled()) sw.performClick();
        }, sw);
        return sw;
    }

    /** A small note below a switch. */
    protected void note(int label) {
        TextView t = text(getString(label), 12, getColor(R.color.faint));
        t.setPadding(dp(12), 0, dp(12), dp(6));
        LinearLayout host = target != null ? target : front;
        host.addView(t);
    }

    protected TextView line(int label, int icon, Runnable r) {
        return line(getString(label), icon, r);
    }

    protected TextView line(String label, int icon, Runnable r) {
        TextView t = pressed(text(label, 14, getColor(R.color.ink)), r);
        android.graphics.drawable.Drawable d = getDrawable(icon).mutate();
        d.setTint(getColor(R.color.ink));
        d.setBounds(0, 0, dp(20), dp(20));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(dp(14));
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(48));
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        registerMenu(t, r, null);
        return t;
    }

    protected TextView pressed(TextView t, Runnable r) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(dp(8));
        t.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(getColor(R.color.bar_rule)), null, shape));
        t.setOnClickListener(v -> r.run());
        t.setFocusable(false);
        return t;
    }

    /** Ends Windows and starts it again on the desktop. */
    void restart() {
        session.stop();
        if (this instanceof MainActivity) launch(null);
        else {
            startActivity(new android.content.Intent(this, MainActivity.class).setAction(android.content.Intent.ACTION_MAIN));
            finish();
        }
    }

    protected int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
